package dev.mmatokovic.pantrio.infra.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@RequiredArgsConstructor
final class HttpLoggingFilter extends OncePerRequestFilter {

    static final String REQUEST_ID_HEADER = "X-Request-Id";
    static final String MDC_REQUEST_ID = "http.request.id";
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final HttpLoggingProperties properties;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        var path = request.getRequestURI().substring(request.getContextPath().length());
        return properties.excludedPaths().stream().anyMatch(excludedPath -> matchesExcludedPath(path, excludedPath));
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        var startNanos = System.nanoTime();
        var requestId = resolveRequestId(request);
        response.setHeader(REQUEST_ID_HEADER, requestId);
        var previousRequestId = MDC.get(MDC_REQUEST_ID);
        MDC.put(MDC_REQUEST_ID, requestId);
        if (properties.diagnostics()) {
            HttpDiagnostics.enable(request);
        }
        try {
            chain.doFilter(request, response);
            logExchange(request, response.getStatus(), System.nanoTime() - startNanos);
        } catch (IOException | ServletException | RuntimeException e) {
            var event = log.atError().addKeyValue("event.outcome", "failure");
            if (response.isCommitted()) {
                event = event.addKeyValue("http.response.status_code", response.getStatus());
            }
            event = HttpFailureDetails.from(e, null).addTo(event);
            describeExchange(event, request, System.nanoTime() - startNanos).log("HTTP request failed");
            throw e;
        } finally {
            if (previousRequestId == null) {
                MDC.remove(MDC_REQUEST_ID);
            } else {
                MDC.put(MDC_REQUEST_ID, previousRequestId);
            }
        }
    }

    private static boolean matchesExcludedPath(String path, String excludedPath) {
        var prefix = excludedPath.startsWith("/") ? excludedPath : "/" + excludedPath;
        if (prefix.length() > 1 && prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    private static String resolveRequestId(HttpServletRequest request) {
        var requestId = request.getHeader(REQUEST_ID_HEADER);
        return requestId != null && REQUEST_ID_PATTERN.matcher(requestId).matches() ? requestId : UUID.randomUUID().toString();
    }

    private static String route(HttpServletRequest request) {
        var pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern instanceof String template ? template : "unmatched";
    }

    private static void logExchange(HttpServletRequest request, int status, long durationNanos) {
        var event = HttpLoggingUtils.eventForStatus(log, status)
            .addKeyValue("http.response.status_code", status)
            .addKeyValue("event.outcome", status >= 400 ? "failure" : "success");
        if (status >= 500 && request.getAttribute(HttpFailureDetails.ATTRIBUTE) instanceof HttpFailureDetails failure) {
            event = failure.addTo(event);
        }
        describeExchange(event, request, durationNanos).log("HTTP request completed");
    }

    private static LoggingEventBuilder describeExchange(LoggingEventBuilder event,
                                                                     HttpServletRequest request, long durationNanos) {
        return HttpDiagnostics.attach(request, event).addKeyValue("event.action", "http.server.request")
            .addKeyValue("http.request.method", switch (request.getMethod()) {
                case "CONNECT", "DELETE", "GET", "HEAD", "OPTIONS", "PATCH", "POST", "PUT", "TRACE" -> request.getMethod();
                default -> "_OTHER";
            })
            .addKeyValue("http.route", route(request))
            .addKeyValue("event.duration", durationNanos);
    }
}
