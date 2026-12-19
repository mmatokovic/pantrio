package dev.mmatokovic.pantrio.infra.logging;

import org.slf4j.Logger;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;

public final class HttpLoggingUtils {

    private HttpLoggingUtils() {
        throw new AssertionError("Utility class!");
    }

    public static LoggingEventBuilder withTraceContext(LoggingEventBuilder event) {
        var result = event;
        var traceId = MDC.get("traceId");
        var spanId = MDC.get("spanId");
        if (traceId != null) {
            result = result.addKeyValue("trace.id", traceId);
        }
        if (spanId != null) {
            result = result.addKeyValue("span.id", spanId);
        }
        return result;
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
