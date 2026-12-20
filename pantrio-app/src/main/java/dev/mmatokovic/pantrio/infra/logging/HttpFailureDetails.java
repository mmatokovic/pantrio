package dev.mmatokovic.pantrio.infra.logging;

import org.jspecify.annotations.Nullable;
import org.slf4j.spi.LoggingEventBuilder;

/** Request-scoped diagnostics. Never retains the original exception or its message. */
public record HttpFailureDetails(String type, @Nullable String code, @Nullable StackTraceElement origin) {

    public static final String ATTRIBUTE = HttpFailureDetails.class.getName();

    public static HttpFailureDetails from(Throwable error, @Nullable String code) {
        var frames = error.getStackTrace();
        return new HttpFailureDetails(error.getClass().getName(), code, code == null && frames.length > 0 ? frames[0] : null);
    }

    LoggingEventBuilder addTo(LoggingEventBuilder event) {
        event = event.addKeyValue("error.type", type);
        if (code != null) {
            event = event.addKeyValue("error.code", code);
        }
        if (origin != null) {
            event = event.addKeyValue("error.origin.function", origin.getClassName() + "." + origin.getMethodName())
                .addKeyValue("error.origin.line", origin.getLineNumber());
        }
        return event;
    }
}
