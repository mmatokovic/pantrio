package dev.mmatokovic.pantrio.infra.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

final class BrowserWriteGuard extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private final AccessDeniedHandler accessDeniedHandler;

    BrowserWriteGuard(AccessDeniedHandler accessDeniedHandler) {
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (permits(request)) {
            filterChain.doFilter(request, response);
        } else {
            accessDeniedHandler.handle(request, response, new AccessDeniedException("Browser origin is not allowed"));
        }
    }

    static boolean permits(HttpServletRequest request) {
        if (SAFE_METHODS.contains(request.getMethod())) {
            return true;
        }

        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (fetchSite != null && !"same-origin".equals(fetchSite)) {
            return false;
        }
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null) {
            return matchesOrigin(request, origin, false);
        }
        String referer = request.getHeader(HttpHeaders.REFERER);
        return referer == null || matchesOrigin(request, referer, true);
    }

    private static boolean matchesOrigin(HttpServletRequest request, String value, boolean allowPath) {
        try {
            var uri = URI.create(value);
            String scheme = uri.getScheme();
            if (scheme == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                || !request.getScheme().equalsIgnoreCase(scheme)
                || !request.getServerName().equalsIgnoreCase(uri.getHost())) {
                return false;
            }
            if (!allowPath && (!uri.getRawPath().isEmpty() || uri.getRawQuery() != null)) {
                return false;
            }
            int port = uri.getPort();
            if (port == -1) {
                port = "https".equalsIgnoreCase(scheme) ? 443 : 80;
            }
            return request.getServerPort() == port;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
