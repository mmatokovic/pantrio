package dev.mmatokovic.pantrio.infra.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@RequiredArgsConstructor
final class HttpLoggingFilter extends OncePerRequestFilter {

    static final String REQUEST_ID_HEADER = "X-Request-Id";
    private static final String MDC_REQUEST_ID = "request.id";
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final HttpLoggingProperties properties;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        var path = request.getRequestURI();
        return properties.excludedPaths().stream().anyMatch(path::contains);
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
        try {
            chain.doFilter(request, response);
            logExchange(request, response.getStatus(), System.nanoTime() - startNanos);
        } catch (IOException | ServletException | RuntimeException e) {
            log.atError()
                .addKeyValue("http.route", route(request))
                .addKeyValue("event.duration", System.nanoTime() - startNanos)
                .addKeyValue("error.type", e.getClass().getName())
                .log("HTTP {} request failed", request.getMethod());
            throw e;
        } finally {
            if (previousRequestId == null) {
                MDC.remove(MDC_REQUEST_ID);
            } else {
                MDC.put(MDC_REQUEST_ID, previousRequestId);
            }
        }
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
        var event = status >= 500 ? log.atError() : status >= 400 ? log.atWarn() : log.atInfo();
        event
            .addKeyValue("http.route", route(request))
            .addKeyValue("http.status_code", status)
            .addKeyValue("event.duration", durationNanos)
            .log("HTTP {} request completed", request.getMethod());
    }
}
