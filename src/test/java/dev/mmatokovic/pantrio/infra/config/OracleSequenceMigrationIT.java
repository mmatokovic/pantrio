package dev.mmatokovic.pantrio.infra.config;

import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

class OracleSequenceMigrationIT {

    @Test
    void migrate_keepNewPooledIdsAboveExistingRowsWithoutRewindingSequences() throws LiquibaseException {
        try (var database = new OracleContainer(DockerImageName.parse("gvenzl/oracle-free:23-slim-faststart"))
            .withUsername("PANTRIO_MIGRATION_TEST")) {
            database.start();
            var dataSource = new DriverManagerDataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword());
            var jdbcTemplate = new JdbcTemplate(dataSource);
            jdbcTemplate.execute("CREATE TABLE items (id NUMBER(19) PRIMARY KEY)");
            jdbcTemplate.execute("CREATE TABLE storage (id NUMBER(19) PRIMARY KEY)");
            jdbcTemplate.execute("CREATE TABLE item_instance (id NUMBER(19) PRIMARY KEY)");
            jdbcTemplate.update("INSERT INTO items (id) VALUES (100)");
            jdbcTemplate.update("INSERT INTO storage (id) VALUES (200)");

            migrate(dataSource, "liquibase.sequences.xml");
            var previousStorageHigh = jdbcTemplate.queryForObject("SELECT storage_seq.NEXTVAL FROM dual", Long.class);
            migrate(dataSource, "liquibase.sequences.align.xml");

            var nextItemHigh = jdbcTemplate.queryForObject("SELECT items_seq.NEXTVAL FROM dual", Long.class);
            var nextStorageHigh = jdbcTemplate.queryForObject("SELECT storage_seq.NEXTVAL FROM dual", Long.class);
            var nextInstanceHigh = jdbcTemplate.queryForObject("SELECT item_instance_seq.NEXTVAL FROM dual", Long.class);

            assertThat(nextItemHigh - 49).isGreaterThan(100L);
            assertThat(nextStorageHigh - 49).isGreaterThan(previousStorageHigh);
            assertThat(nextInstanceHigh).isEqualTo(1L);
        }
    }

    private static void migrate(DataSource dataSource, String changelog) throws LiquibaseException {
        var liquibase = new SpringLiquibase();
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/" + changelog);
        liquibase.afterPropertiesSet();
    }
}
