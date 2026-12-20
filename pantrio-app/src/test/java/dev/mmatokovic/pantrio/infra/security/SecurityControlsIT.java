package dev.mmatokovic.pantrio.infra.security;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import dev.mmatokovic.pantrio.domain.storage.StorageRequest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class SecurityControlsIT extends BaseIntegrationTest {

    @Test
    void exposeProbeWithoutCredentials() {
        RestAssured.given().get("/actuator/health/liveness").then().statusCode(HttpStatus.OK.value());
    }

    @Test
    void requireMetricsRoleForPrometheus() {
        RestAssured.given().get("/actuator/prometheus").then().statusCode(HttpStatus.UNAUTHORIZED.value());
        RestAssured.given().auth().preemptive().basic(USER_NAME, USER_PWD)
            .get("/actuator/prometheus").then().statusCode(HttpStatus.FORBIDDEN.value());
        RestAssured.given().auth().preemptive().basic("prometheus", "prometheus")
            .get("/actuator/prometheus").then().statusCode(HttpStatus.OK.value());
    }

    @Test
    void disableApiDocumentationAndExtraActuatorEndpointsByDefault() {
        for (String endpoint : new String[]{"/v3/api-docs", "/swagger-ui/index.html", "/actuator/info", "/actuator/metrics"}) {
            RestAssured.given().auth().preemptive().basic(USER_NAME, USER_PWD)
                .get(endpoint).then().statusCode(HttpStatus.NOT_FOUND.value());
        }
    }

    @Test
    void applyBrowserWritePolicyInTheSecurityChain() {
        RestAssured.given()
            .auth().preemptive().basic(USER_NAME, USER_PWD)
            .header("Sec-Fetch-Site", "same-site")
            .contentType(ContentType.JSON)
            .body(new StorageRequest("Browser policy storage", null, false))
            .post("/api/v1/storages")
            .then().statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void allowSameOriginAuthenticatedStorageWrite() {
        try {
            RestAssured.given()
                .auth().preemptive().basic(USER_NAME, USER_PWD)
                .header("Sec-Fetch-Site", "same-origin")
                .header("Origin", "http://localhost:" + RestAssured.port)
                .contentType(ContentType.JSON)
                .body(new StorageRequest("Security controls storage", null, false))
                .post("/api/v1/storages")
                .then().statusCode(HttpStatus.CREATED.value());
        } finally {
            jdbcTemplate.update("DELETE FROM storage WHERE name = ?", "Security controls storage");
        }
    }
}
