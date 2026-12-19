package dev.mmatokovic.pantrio.infra.logging;

import org.slf4j.Logger;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;

public final class HttpLoggingUtils {

    private HttpLoggingUtils() {
        throw new AssertionError("Utility class!");
    }

    public static LoggingEventBuilder withTraceContext(LoggingEventBuilder event) {
        var traceId = MDC.get("traceId");
        var spanId = MDC.get("spanId");
        if (traceId != null) {
            event.addKeyValue("trace.id", traceId);
        }
        if (spanId != null) {
            event.addKeyValue("span.id", spanId);
        }
        return event;
    }

    static LoggingEventBuilder eventForStatus(Logger logger, int status) {
        if (status >= 500) {
            return logger.atError();
        }
        if (status >= 400) {
            return logger.atWarn();
        }
        return logger.atInfo();
    }
}
