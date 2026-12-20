package dev.mmatokovic.pantrio.infra.logging;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.data.domain.Pageable;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/** Fixed, typed projections selected by the MVC endpoints. Never holds a request or response body. */
public final class HttpDiagnostics {

    private static final String ATTRIBUTE = HttpDiagnostics.class.getName();
    private final Map<String, Number> fields = new LinkedHashMap<>();

    private HttpDiagnostics() {
    }

    static void enable(HttpServletRequest request) {
        request.setAttribute(ATTRIBUTE, new HttpDiagnostics());
    }

    static LoggingEventBuilder attach(HttpServletRequest request, LoggingEventBuilder event) {
        var result = event;
        if (request.getAttribute(ATTRIBUTE) instanceof HttpDiagnostics diagnostics) {
            for (var field : diagnostics.fields.entrySet()) {
                result = result.addKeyValue(field.getKey(), field.getValue());
            }
        }
        return result;
    }

    public static void page(Pageable page) {
        var diagnostics = current();
        if (diagnostics != null && page.isPaged()) {
            diagnostics.fields.put("pantrio.diagnostics.query.page", page.getPageNumber());
            diagnostics.fields.put("pantrio.diagnostics.query.size", page.getPageSize());
        }
    }

    public static void resultCount(int count) {
        put("pantrio.diagnostics.response.result_count", count);
    }

    public static void requestQuantity(int quantity) {
        put("pantrio.diagnostics.request.quantity", quantity);
    }

    public static void responseQuantity(long quantity) {
        put("pantrio.diagnostics.response.quantity", quantity);
    }

    private static void put(String key, Number value) {
        var diagnostics = current();
        if (diagnostics != null) {
            diagnostics.fields.put(key, value);
        }
    }

    private static @Nullable HttpDiagnostics current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
            && attributes.getRequest().getAttribute(ATTRIBUTE) instanceof HttpDiagnostics diagnostics) {
            return diagnostics;
        }
        return null;
    }
}
