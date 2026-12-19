package dev.mmatokovic.pantrio.infra.logging;

import org.slf4j.Logger;
import org.slf4j.spi.LoggingEventBuilder;

final class HttpLoggingUtils {

    private HttpLoggingUtils() {
        throw new AssertionError("Utility class!");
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
