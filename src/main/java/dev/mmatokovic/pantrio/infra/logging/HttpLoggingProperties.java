package dev.mmatokovic.pantrio.infra.logging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

@ConfigurationProperties(prefix = "pantrio.logging.http")
public record HttpLoggingProperties(
    @DefaultValue({"actuator", "swagger-ui", "v3/api-docs"}) List<String> excludedPaths
) {
}
