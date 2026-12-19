package dev.mmatokovic.pantrio.infra.logging;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HttpLoggingPropertiesShould {

    @Test
    void bind_applyDefaults_whenNothingIsConfigured() {
        var properties = new Binder(new MapConfigurationPropertySource(Map.of()))
            .bindOrCreate("pantrio.logging.http", HttpLoggingProperties.class);

        assertThat(properties).isEqualTo(new HttpLoggingProperties(
            List.of("actuator", "swagger-ui", "v3/api-docs")));
    }

    @Test
    void bind_keepConfiguredExcludedPaths() {
        var properties = new Binder(new MapConfigurationPropertySource(Map.of("pantrio.logging.http.excluded-paths[0]", "health")))
            .bindOrCreate("pantrio.logging.http", HttpLoggingProperties.class);

        assertThat(properties).isEqualTo(new HttpLoggingProperties(List.of("health")));
    }
}
