package dev.mmatokovic.pantrio.api;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import dev.mmatokovic.pantrio.domain.product.Product;
import dev.mmatokovic.pantrio.domain.product.ProductRepository;
import dev.mmatokovic.pantrio.infra.error.ErrorResponse;
import io.restassured.RestAssured;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static dev.mmatokovic.pantrio.infra.job.QuartzConfig.JOB_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;

class EnrichmentAdmissionIT extends BaseIntegrationTest {

    @MockitoBean
    private ProductRepository productRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    @AfterEach
    void clearItemFixtures() {
        jdbcTemplate.execute("DELETE FROM ITEM_INSTANCE");
        jdbcTemplate.execute("DELETE FROM ITEMS");
    }

    @Test
    void executeJob_returns409WithoutCreatingExecution_whenAnotherSessionHoldsAdmission() throws Exception {
        var previousExecutionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class);
        try (var otherReplica = dataSource.getConnection();
             var statement = otherReplica.prepareStatement("SELECT job_name FROM pantrio_job_admission WHERE job_name = ? FOR UPDATE")) {
            otherReplica.setAutoCommit(false);
            statement.setString(1, JOB_NAME);
            try (var row = statement.executeQuery()) {
                assertThat(row.next()).isTrue();
            }

            try {
                ErrorResponse response = RestAssured.given()
                    .auth().basic(USER_NAME, USER_PWD)
                    .when()
                    .post("/api/v1/pull/job")
                    .then()
                    .statusCode(HttpStatus.CONFLICT.value())
                    .extract().as(ErrorResponse.class);

                assertThat(response).isEqualTo(new ErrorResponse(409, "Job itemEnrichmentJob is already running", null));
                assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class)).isEqualTo(previousExecutionCount);
            } finally {
                otherReplica.rollback();
            }
        }

        RestAssured.given()
            .auth().basic(USER_NAME, USER_PWD)
            .when()
            .post("/api/v1/pull/job")
            .then()
            .statusCode(HttpStatus.ACCEPTED.value());

        await().atMost(Duration.ofSeconds(30)).until(() -> jobRepository.findRunningJobExecutions(JOB_NAME).isEmpty());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class)).isEqualTo(previousExecutionCount + 1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT status FROM batch_job_execution WHERE job_execution_id = (SELECT MAX(job_execution_id) FROM batch_job_execution)",
            String.class)).isEqualTo("COMPLETED");
    }

    @Test
    void executeJob_returns409AfterAdmissionReleasesWhileTheFirstExecutionIsRunning() throws Exception {
        jdbcTemplate.update("INSERT INTO items (id, name, barcode, created_at) VALUES (1, 'Unknown', '737628064502', CURRENT_TIMESTAMP)");
        var previousExecutionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(productRepository.getProductByBarcode("737628064502")).thenAnswer(invocation -> {
            started.countDown();
            if (!release.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Test did not release product lookup");
            }
            return new Product("737628064502", "Pasta", 500L, "g", "https://example.com/pasta.jpg");
        });

        try {
            RestAssured.given()
                .auth().basic(USER_NAME, USER_PWD)
                .when()
                .post("/api/v1/pull/job")
                .then()
                .statusCode(HttpStatus.ACCEPTED.value());
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

            try (var otherReplica = dataSource.getConnection();
                 var statement = otherReplica.prepareStatement("SELECT job_name FROM pantrio_job_admission WHERE job_name = ? FOR UPDATE NOWAIT")) {
                otherReplica.setAutoCommit(false);
                statement.setString(1, JOB_NAME);
                try (var row = statement.executeQuery()) {
                    assertThat(row.next()).isTrue();
                } finally {
                    otherReplica.rollback();
                }
            }

            RestAssured.given()
                .auth().basic(USER_NAME, USER_PWD)
                .when()
                .post("/api/v1/pull/job")
                .then()
                .statusCode(HttpStatus.CONFLICT.value());
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM batch_job_execution", Long.class)).isEqualTo(previousExecutionCount + 1);
        } finally {
            release.countDown();
            await().atMost(Duration.ofSeconds(30)).until(() -> jobRepository.findRunningJobExecutions(JOB_NAME).isEmpty());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM items WHERE id = 1", String.class)).isEqualTo("Pasta");
    }
}
