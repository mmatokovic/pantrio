package dev.mmatokovic.pantrio.infra.logging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class HttpLoggingLocalIT {

    @Test
    void console_emitReadableRequestAndStructuredFields(@TempDir Path tempDir) throws Exception {
        var stdout = tempDir.resolve("local-console.log");
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        // Spring Boot's logging system is JVM-global, so test the local profile in a fresh process.
        var process = new ProcessBuilder(java, "-cp", classpath, LocalLoggingProbe.class.getName())
            .redirectErrorStream(true)
            .redirectOutput(stdout.toFile())
            .start();
        try {
            var exited = process.waitFor(30, TimeUnit.SECONDS);
            if (!exited) {
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
            var output = Files.readString(stdout);
            assertThat(exited).as("Local logging process should exit. Output:%n%s", output).isTrue();
            assertThat(process.exitValue()).as(output).isZero();
            var lines = output.lines()
                .filter(line -> line.contains("HTTP request completed") && line.contains("local-console-request"))
                .toList();
            assertThat(lines).as("Local logging output:%n%s", output).singleElement().satisfies(line -> assertThat(line)
                .doesNotStartWith("{")
                .contains("http.request.method", "GET", "http.route", "/items", "http.response.status_code", "200", "event.duration"));
        } finally {
            process.destroyForcibly();
        }
    }

    public static final class LocalLoggingProbe {

        private LocalLoggingProbe() {
        }

        public static void main(String[] args) throws Exception {
            var application = new SpringApplication(LocalLoggingProbe.class);
            application.setWebApplicationType(WebApplicationType.NONE);
            application.setAdditionalProfiles("local");
            try (var context = application.run(args)) {
                var request = new MockHttpServletRequest("GET", "/api/v1/items");
                request.addHeader(HttpLoggingFilter.REQUEST_ID_HEADER, "local-console-request");
                request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/{version}/items");
                var response = new MockHttpServletResponse();
                var filter = new HttpLoggingFilter(new HttpLoggingProperties(List.of()));
                filter.doFilter(request, response, (actualRequest, actualResponse) -> response.setStatus(HttpStatus.OK.value()));
            }
        }
    }
}
