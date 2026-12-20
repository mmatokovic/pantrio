package dev.mmatokovic.pantrio.api;

import dev.mmatokovic.pantrio.domain.product.Product;
import dev.mmatokovic.pantrio.domain.product.ProductRepository;
import io.restassured.RestAssured;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.Map;

import static dev.mmatokovic.pantrio.infra.job.QuartzConfig.JOB_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.Mockito.when;

@ActiveProfiles("postgresql")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
@Import(PostgresRuntimeIT.PostgresConfig.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "security.user.password=postgres-test",
    "security.prometheus.password=postgres-prometheus",
    "batch.job.schedule=0 0 0 1 1 ? 2099",
    "spring.quartz.scheduler-name=pantrio-postgresql-test",
    "spring.quartz.properties.org.quartz.scheduler.instanceName=pantrio-postgresql-test",
    "openfoodfacts.host=http://127.0.0.1:1",
    "OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:1",
    "management.tracing.export.enabled=false",
    "management.otlp.metrics.export.enabled=false"
})
class PostgresRuntimeIT {

    @LocalServerPort
    private int port;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Scheduler scheduler;

    @MockitoBean
    private ProductRepository productRepository;

    @Test
    void exerciseSchemaStockQuartzAndRealBatchAdmission(CapturedOutput output) throws Exception {
        assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("pantrio");
        assertThat(scheduler.isStarted()).isTrue();
        assertThat(scheduler.getMetaData().isJobStoreClustered()).isTrue();
        assertThat(scheduler.checkExists(JobKey.jobKey(JOB_NAME))).isTrue();

        var storageName = "private-postgres-storage-marker";
        var storage = request().body(Map.of("name", storageName)).post("/api/v2/storages")
            .then().statusCode(201).extract().jsonPath().getLong("id");
        // The normal API checks storage names before insert. Exercise the real driver conflict directly.
        assertThatThrownBy(() -> jdbc.update("INSERT INTO storage (name) VALUES (?)", storageName))
            .isInstanceOf(DataIntegrityViolationException.class).hasMessageNotContaining(storageName);
        var item = request().body(Map.of("name", "Postgres stock", "barcode", "737628064502")).post("/api/v2/items")
            .then().statusCode(201).extract().jsonPath().getLong("id");
        var stockPath = "/api/v2/storages/" + storage + "/items";
        request().body(Map.of("itemId", item, "quantity", 2, "expiryDate", "2030-01-02")).post(stockPath)
            .then().statusCode(201).body("quantity", equalTo(2));
        request().body(Map.of("itemId", item, "quantity", 2)).post(stockPath)
            .then().statusCode(409).body("message", equalTo("Item instance with same storage and item already exists"));
        request().body(Map.of("quantity", 7, "expiryDate", "2030-01-03")).put(stockPath + "/" + item)
            .then().statusCode(200).body("quantity", equalTo(7)).body("expiryDate", equalTo("2030-01-03"));
        request().get(stockPath).then().statusCode(200).body("[0].quantity", equalTo(7));
        request().delete("/api/v2/items/" + item)
            .then().statusCode(409).body("message", equalTo("Item is still stocked in a storage"));

        try (var secondConnection = dataSource.getConnection();
             var statement = secondConnection.prepareStatement(
                "SELECT job_name FROM pantrio_job_admission WHERE job_name = ? FOR UPDATE")) {
            secondConnection.setAutoCommit(false);
            statement.setString(1, JOB_NAME);
            try (var row = statement.executeQuery()) {
                assertThat(row.next()).isTrue();
            }
            try {
                request().post("/api/v2/pull/job").then().statusCode(409)
                    .body("message", equalTo("Job itemEnrichmentJob is already running"));
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class)).isZero();
            } finally {
                secondConnection.rollback();
            }
        }

        when(productRepository.getProductByBarcode("737628064502"))
            .thenReturn(new Product("737628064502", "Enriched on Postgres", 500L, "g", "https://example.com/product.jpg"));
        request().post("/api/v2/pull/job").then().statusCode(202);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("SELECT status FROM batch_job_execution", String.class)).isEqualTo("COMPLETED");
            assertThat(jdbc.queryForObject("SELECT name FROM items WHERE id = ?", String.class, item))
                .isEqualTo("Enriched on Postgres");
        });
        request().delete(stockPath + "/" + item).then().statusCode(204);
        request().delete("/api/v2/items/" + item).then().statusCode(204);
        request().delete("/api/v2/storages/" + storage).then().statusCode(204);
        assertThat(output.getAll()).doesNotContain(storageName);
    }

    private RequestSpecification request() {
        return RestAssured.given().port(port).auth().preemptive().basic("user", "postgres-test")
            .contentType("application/json");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresConfig {

        @Bean
        @ServiceConnection(type = JdbcConnectionDetails.class)
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:17"))
                .withInitScript("postgresql-test-init.sql");
        }
    }
}
