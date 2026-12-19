package dev.mmatokovic.pantrio;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;

final class SchemaMigration {

    private SchemaMigration() {
    }

    static void run() {
        new SpringApplicationBuilder(MigrationSources.class)
            .web(WebApplicationType.NONE)
            .run("--spring.main.web-application-type=none", "--spring.liquibase.enabled=true")
            .close();
    }

    @ImportAutoConfiguration({DataSourceAutoConfiguration.class, LiquibaseAutoConfiguration.class})
    private static final class MigrationSources {
    }
}
