package dev.mmatokovic.pantrio.infra.logging;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles({"default", "local"})
@ExtendWith(OutputCaptureExtension.class)
class HttpLoggingLocalIT extends BaseIntegrationTest {

    @Test
    void console_emitReadableRequestAndStructuredFields(CapturedOutput output) {
        var requestId = "local-console-request";

        RestAssured.given()
            .auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("X-Request-Id", requestId)
            .when()
            .get("/api/v1/items")
            .then()
            .statusCode(HttpStatus.OK.value());

        var lines = output.getOut().lines()
            .filter(line -> line.contains("HTTP request completed") && line.contains(requestId))
            .toList();
        assertThat(lines).singleElement().satisfies(line -> assertThat(line)
            .doesNotStartWith("{")
            .contains("http.request.method", "GET", "http.route", "/items", "http.response.status_code", "200", "event.duration"));
    }
}
