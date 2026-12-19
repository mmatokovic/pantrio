package dev.mmatokovic.pantrio.infra.logging;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "management.tracing.sampling.probability=1.0")
class HttpLoggingEcsIT extends BaseIntegrationTest {

    @Test
    void console_emitCorrelatedEcsWithoutRawHttpContent(CapturedOutput output) {
        var requestId = "ecs-smoke-request";
        var traceId = "4bf92f3577b34da6a3ce929d0e0e4736";
        stubFor(get(urlPathEqualTo("/api/v2/product/737628064502"))
            .willReturn(aResponse().withStatus(429)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":\"private-upstream-body-marker\"}")));

        RestAssured.given()
            .auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("X-Request-Id", requestId)
            .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
            .header("X-Api-Key", "private-header-marker")
            .queryParam("extra", "private-query-marker")
            .when()
            .get("/api/v1/products/737628064502")
            .then()
            .statusCode(HttpStatus.BAD_GATEWAY.value())
            .header("X-Request-Id", requestId);

        var stdout = output.getOut();
        var mapper = JsonMapper.shared();
        var events = stdout.lines()
            .filter(line -> line.startsWith("{"))
            .map(mapper::readTree)
            .filter(event -> requestId.equals(event.path("http.request.id").asString()))
            .toList();
        assertThat(events)
            .filteredOn(event -> "HTTP request completed".equals(event.path("message").asString()))
            .singleElement()
            .satisfies(event -> {
                assertThat(event.path("@timestamp").asString()).isNotBlank();
                assertThat(event.path("log.level").asString()).isEqualTo("ERROR");
                assertThat(event.path("service.name").asString()).isEqualTo("pantrio");
                assertThat(event.path("service.version").asString()).isNotBlank();
                assertThat(event.path("trace.id").asString()).isEqualTo(traceId);
                assertThat(event.path("span.id").asString()).matches("[0-9a-f]{16}");
                assertThat(event.path("http.request.method").asString()).isEqualTo("GET");
                assertThat(event.path("http.route").asString()).startsWith("/api/").endsWith("/products/{code}");
                assertThat(event.path("http.response.status_code").asInt()).isEqualTo(502);
                assertThat(event.path("event.duration").isIntegralNumber()).isTrue();
                assertThat(event.path("event.duration").asLong()).isPositive();
            });
        assertThat(events)
            .anySatisfy(event -> {
                assertThat(event.path("message").asString()).isEqualTo("HTTP outbound response headers received");
                assertThat(event.path("http.request.method").asString()).isEqualTo("GET");
                assertThat(event.path("http.response.status_code").asInt()).isEqualTo(429);
                assertThat(event.path("event.duration").isIntegralNumber()).isTrue();
            });
        assertThat(events)
            .anySatisfy(event -> {
                assertThat(event.path("message").asString()).isEqualTo("Request failed");
                assertThat(event.path("error.type").asString()).endsWith(".ProductLookupException");
                assertThat(event.path("error.stack_trace").isMissingNode()).isTrue();
            });
        assertThat(stdout).doesNotContain(
            "private-upstream-body-marker", "private-query-marker", "private-header-marker", "dXNlcjp1c2VycHdk",
            "/api/v1/products/737628064502", "/api/v2/product/737628064502");
    }
}
