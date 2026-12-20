package dev.mmatokovic.pantrio.infra.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

import java.util.Map;

/** Projects tracing infrastructure's existing MDC into ECS without creating or accessing spans. */
public final class TraceContextJsonCustomizer implements StructuredLoggingJsonMembersCustomizer<ILoggingEvent> {

    @Override
    public void customize(JsonWriter.Members<ILoggingEvent> members) {
        members.add("trace", event -> identifier(event, "traceId")).whenNotNull();
        members.add("span", event -> identifier(event, "spanId")).whenNotNull();
    }

    private static @Nullable Map<String, String> identifier(ILoggingEvent event, String key) {
        var value = event.getMDCPropertyMap().get(key);
        return value == null ? null : Map.of("id", value);
    }
}
