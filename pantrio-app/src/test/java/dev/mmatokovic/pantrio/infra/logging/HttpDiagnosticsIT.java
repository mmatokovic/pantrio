package dev.mmatokovic.pantrio.infra.logging;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import io.restassured.RestAssured;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "pantrio.logging.http.diagnostics=true")
class HttpDiagnosticsIT extends BaseIntegrationTest {

    @Test
    void console_emitOnlySelectedTypedFields(CapturedOutput output) {
        jdbcTemplate.update("INSERT INTO storage (id, name) VALUES (51, 'private-storage-marker')");
        jdbcTemplate.update("INSERT INTO items (id, name) VALUES (52, 'private-item-marker')");

        request("diagnostics-list")
            .queryParam("page", 0).queryParam("size", 7).queryParam("private-param", "private-query-marker")
            .when().get("/api/v1/items").then().statusCode(200);
        request("diagnostics-stock")
            .contentType("application/json")
            .body("""
                {"itemId":52,"quantity":3,"expiryDate":"2090-06-21"}
                """)
            .when().post("/api/v1/storages/51/items").then().statusCode(201);
        request("diagnostics-invalid")
            .contentType("application/json")
            .body("""
                {"itemId":52,"quantity":-1,"expiryDate":"2090-06-21"}
                """)
            .when().post("/api/v1/storages/51/items").then().statusCode(400);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(events(output, "diagnostics-list")).singleElement().satisfies(event -> {
                assertThat(event.at("/pantrio/diagnostics/query/page").asInt()).isZero();
                assertThat(event.at("/pantrio/diagnostics/query/page").isIntegralNumber()).isTrue();
                assertThat(event.at("/pantrio/diagnostics/query/size").asInt()).isEqualTo(7);
                assertThat(event.at("/pantrio/diagnostics/response/result_count").asInt()).isEqualTo(1);
            });
            assertThat(events(output, "diagnostics-stock")).singleElement().satisfies(event -> {
                assertThat(event.at("/pantrio/diagnostics/request/quantity").asInt()).isEqualTo(3);
                assertThat(event.at("/pantrio/diagnostics/response/quantity").asInt()).isEqualTo(3);
            });
            assertThat(events(output, "diagnostics-invalid")).singleElement().satisfies(event ->
                assertThat(event.at("/pantrio/diagnostics").isMissingNode()).isTrue());
        });
        assertThat(output.getOut()).doesNotContain("private-query-marker", "private-param", "private-header-marker",
            "private-item-marker", "private-storage-marker", "2090-06-21");
    }

    private RequestSpecification request(String id) {
        return RestAssured.given().auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("X-Request-Id", id).header("X-Api-Key", "private-header-marker");
    }

    private static List<JsonNode> events(CapturedOutput output, String requestId) {
        return output.getOut().lines().filter(line -> line.startsWith("{") && line.endsWith("}"))
            .map(JsonMapper.shared()::readTree)
            .filter(event -> requestId.equals(event.at("/http/request/id").asString()))
            .toList();
    }
}
