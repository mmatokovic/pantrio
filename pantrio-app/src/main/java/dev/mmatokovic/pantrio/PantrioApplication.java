package dev.mmatokovic.pantrio;

import dev.mmatokovic.pantrio.infra.jdbc.SchemaMigration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.resilience.annotation.EnableResilientMethods;

@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
@ConfigurationPropertiesScan
@EnableResilientMethods
@SpringBootApplication
public class PantrioApplication {

    public static void main(String[] args) {
        if (args.length == 1 && "migrate".equals(args[0])) {
            SchemaMigration.run();
            return;
        }
        SpringApplication.run(PantrioApplication.class, args);
    }
}
