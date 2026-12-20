package dev.mmatokovic.pantrio.infra.logging;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "management.tracing.sampling.probability=1.0")
class HttpLoggingEcsIT extends BaseIntegrationTest {

    @Test
    void console_emitCorrelatedEcsWithoutRawHttpContent(CapturedOutput output) {
        var requestId = "ecs-smoke-request";
        stubFor(get(urlPathEqualTo("/api/v2/product/737628064502"))
            .willReturn(aResponse().withStatus(429)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":\"private-upstream-body-marker\"}")));

        RestAssured.given()
            .auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("X-Request-Id", requestId)
            .header("X-Api-Key", "private-header-marker")
            .queryParam("extra", "private-query-marker")
            .when()
            .get("/api/v1/products/737628064502")
            .then()
            .statusCode(HttpStatus.BAD_GATEWAY.value())
            .header("X-Request-Id", requestId);

        // The response can reach the client before the servlet filter writes its completion event.
        var mapper = JsonMapper.shared();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(requestEvents(output.getOut(), mapper, requestId))
            .as("ECS completion for request %s", requestId)
            .filteredOn(HttpLoggingEcsIT::isInboundCompletion)
            .hasSize(1));

        var stdout = output.getOut();
        var events = requestEvents(stdout, mapper, requestId);
        var inbound = events.stream()
            .filter(HttpLoggingEcsIT::isInboundCompletion)
            .findFirst().orElseThrow();
        var traceId = inbound.at("/trace/id").asString();
        var serverSpanId = inbound.at("/span/id").asString();
        assertThat(traceId).matches("[0-9a-f]{32}");
        assertThat(serverSpanId).matches("[0-9a-f]{16}");

        assertThat(events)
            .filteredOn(HttpLoggingEcsIT::isInboundCompletion)
            .singleElement()
            .satisfies(event -> {
                assertThat(event.path("@timestamp").asString()).isNotBlank();
                assertThat(event.at("/log/level").asString()).isEqualTo("ERROR");
                assertThat(event.at("/service/name").asString()).isEqualTo("pantrio");
                assertThat(event.at("/service/version").asString()).isNotBlank();
                assertThat(event.at("/trace/id").asString()).isEqualTo(traceId);
                assertThat(event.at("/span/id").asString()).matches("[0-9a-f]{16}");
                assertThat(event.at("/http/request/method").asString()).isEqualTo("GET");
                assertThat(event.at("/http/route").asString()).startsWith("/api/").endsWith("/products/{code}");
                assertThat(event.at("/http/response/status_code").asInt()).isEqualTo(502);
                assertThat(event.at("/event/duration").isIntegralNumber()).isTrue();
                assertThat(event.at("/event/duration").asLong()).isPositive();
                assertThat(event.at("/event/action").asString()).isEqualTo("http.server.request");
                assertThat(event.at("/error/type").asString()).endsWith(".ProductLookupException");
                assertThat(event.at("/error/code").asString()).isEqualTo("PROVIDER_FAILURE");
                assertThat(event.at("/error/stack_trace").isMissingNode()).isTrue();
                assertThat(event.path("traceId").isMissingNode()).isTrue();
            });
        assertThat(events)
            .filteredOn(event -> "http.client.request".equals(event.at("/event/action").asString()))
            .hasSize(3)
            .allSatisfy(event -> {
                assertThat(event.path("message").asString()).isEqualTo("HTTP outbound response headers received");
                assertThat(event.at("/http/request/method").asString()).isEqualTo("GET");
                assertThat(event.at("/http/response/status_code").asInt()).isEqualTo(429);
                assertThat(event.at("/trace/id").asString()).isEqualTo(traceId);
                assertThat(event.at("/span/id").asString()).matches("[0-9a-f]{16}").isNotEqualTo(serverSpanId);
                assertThat(event.at("/event/duration").isIntegralNumber()).isTrue();
            });
        assertThat(events).hasSize(4); // One inbound completion and three configured upstream attempts.
        assertThat(stdout).doesNotContain(
            "private-upstream-body-marker", "private-query-marker", "private-header-marker", "dXNlcjp1c2VycHdk",
            "/api/v1/products/737628064502", "/api/v2/product/737628064502");
    }

    @Test
    void console_omitDiagnosticsByDefault(CapturedOutput output) {
        var requestId = "ecs-default-diagnostics";
        RestAssured.given().auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("X-Request-Id", requestId)
            .queryParam("size", 3)
            .when().get("/api/v1/items").then().statusCode(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(
            requestEvents(output.getOut(), JsonMapper.shared(), requestId)).singleElement().satisfies(event ->
                assertThat(event.at("/pantrio/diagnostics").isMissingNode()).isTrue()));
    }

    private static List<JsonNode> requestEvents(String stdout, JsonMapper mapper, String requestId) {
        return stdout.lines()
            .filter(line -> line.startsWith("{") && line.endsWith("}"))
            .map(mapper::readTree)
            .filter(event -> requestId.equals(event.at("/http/request/id").asString()))
            .toList();
    }

    private static boolean isInboundCompletion(JsonNode event) {
        return "HTTP request completed".equals(event.path("message").asString());
    }
}
