package dev.mmatokovic.pantrio.infra.jdbc;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;

public final class SchemaMigration {

    private SchemaMigration() {
    }

    public static void run() {
        new SpringApplicationBuilder(MigrationSources.class)
            .web(WebApplicationType.NONE)
            .run("--spring.main.web-application-type=none", "--spring.liquibase.enabled=true")
            .close();
    }

    @ImportAutoConfiguration({DataSourceAutoConfiguration.class, LiquibaseAutoConfiguration.class})
    private static final class MigrationSources {
    }
}
