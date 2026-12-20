package dev.mmatokovic.pantrio.contract;

import dev.mmatokovic.pantrio.BaseIntegrationTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exports the frozen and the exposed OpenAPI documents to {@code target/contract}.
 * The compatibility check itself runs in the {@code openapi-diff-maven} plugin (verify phase),
 * because openapi-diff cannot share a classpath with springdoc's swagger-core 3.
 */
@TestPropertySource(properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
class ContractFreezeIT extends BaseIntegrationTest {

    private static final Path CONTRACT_DIR = Path.of("target", "contract");

    @Autowired
    private JsonMapper jsonMapper;

    @Value("classpath:/openapi.json")
    private Resource expectedOpenApi;

    @Test
    void apiDocs_exportsExposedAndFrozenContract() throws IOException {
        var actualOpenApiJson = prettify(RestAssured.given()
            .auth().basic(USER_NAME, USER_PWD)
            .when()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract().asString());
        var expectedOpenApiJson = prettify(expectedOpenApi.getContentAsString(UTF_8).replace(":8080", ""));

        Files.createDirectories(CONTRACT_DIR);
        var expected = Files.writeString(CONTRACT_DIR.resolve("expected.json"), expectedOpenApiJson, UTF_8);
        var actual = Files.writeString(CONTRACT_DIR.resolve("actual.json"), actualOpenApiJson, UTF_8);

        assertThat(expected).isNotEmptyFile();
        assertThat(actual).isNotEmptyFile();
    }

    private String prettify(String json) {
        return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsString(jsonMapper.readValue(json, Map.class));
    }
}
