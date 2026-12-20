package dev.mmatokovic.pantrio.infra.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpLoggingFilterShould {

    @Test
    void logRouteMetadataWithoutBufferingOrRecordingHttpContent() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/v1/items/private-path");
        request.setQueryString("key=private-query");
        request.addHeader("X-Api-Key", "private-header");
        request.addHeader("X-Request-Id", "request-42");
        request.setContent("private-request-body".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        var filter = new HttpLoggingFilter(new HttpLoggingProperties(List.of()));

        var logger = (Logger) LoggerFactory.getLogger(HttpLoggingFilter.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        MDC.put(HttpLoggingFilter.MDC_REQUEST_ID, "parent-42");
        try {
            filter.doFilter(request, response, (actualRequest, actualResponse) -> {
                assertThat(actualRequest).isSameAs(request);
                assertThat(actualResponse).isSameAs(response);
                assertThat(MDC.get(HttpLoggingFilter.MDC_REQUEST_ID)).isEqualTo("request-42");
                actualRequest.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/items/{id}");
                response.setStatus(400);
                actualResponse.getWriter().write("private-response-body");
            });

            assertThat(response.getHeader("X-Request-Id")).isEqualTo("request-42");
            assertThat(response.getContentAsString()).isEqualTo("private-response-body");
            assertThat(MDC.get(HttpLoggingFilter.MDC_REQUEST_ID)).isEqualTo("parent-42");
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("HTTP request completed");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key)
                    .containsExactlyInAnyOrder("event.action", "http.request.method", "http.route", "http.response.status_code", "event.outcome", "event.duration");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.value)
                    .contains("http.server.request", "POST", "/api/v1/items/{id}", 400);
            });
        } finally {
            MDC.remove(HttpLoggingFilter.MDC_REQUEST_ID);
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void logUnexpectedServerFailureOnceWithoutCapturingThrowable() throws Exception {
        var request = new MockHttpServletRequest("PRIVATE-VERB", "/private-path");
        var response = new MockHttpServletResponse();
        var filter = new HttpLoggingFilter(new HttpLoggingProperties(List.of()));
        var logger = (Logger) LoggerFactory.getLogger(HttpLoggingFilter.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            filter.doFilter(request, response, (actualRequest, actualResponse) -> {
                actualRequest.setAttribute(HttpFailureDetails.ATTRIBUTE,
                    HttpFailureDetails.from(new IllegalStateException("private-exception"), null));
                response.setStatus(500);
            });
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getThrowableProxy()).isNull();
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.value)
                    .contains("_OTHER", 500, "failure", IllegalStateException.class.getName())
                    .doesNotContain("private-exception", "/private-path", "PRIVATE-VERB");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key)
                    .contains("error.origin.function", "error.origin.line");
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "/warehouse/actuator, true",
        "/warehouse/actuator/health, true",
        "/warehouse/swagger-ui/index.html, true",
        "/warehouse/v3/api-docs/swagger-config, true",
        "/warehouse/api/v1/items/actuator, false",
        "/warehouse/swagger-ui-extra, false",
        "/warehouse/v3/api-docs-extra, false"
    })
    void shouldNotFilter_matchOnlyContextRelativeRoutePrefixes(String uri, boolean excluded) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setContextPath("/warehouse");
        var filter = new HttpLoggingFilter(new HttpLoggingProperties(List.of("actuator", "/swagger-ui/", "v3/api-docs")));

        assertThat(filter.shouldNotFilter(request)).isEqualTo(excluded);
    }

    @Test
    void doFilter_replaceInvalidIdAndCleanMdcEvenWhenRequestFails() {
        var request = new MockHttpServletRequest("GET", "/api/v1/items/private-path");
        request.addHeader(HttpLoggingFilter.REQUEST_ID_HEADER, "unsafe request id");
        var response = new MockHttpServletResponse();
        var filter = new HttpLoggingFilter(new HttpLoggingProperties(List.of()));

        assertThatThrownBy(() -> filter.doFilter(request, response, (actualRequest, actualResponse) -> {
            assertThat(response.getHeader(HttpLoggingFilter.REQUEST_ID_HEADER))
                .matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}");
            assertThat(MDC.get(HttpLoggingFilter.MDC_REQUEST_ID)).isEqualTo(response.getHeader(HttpLoggingFilter.REQUEST_ID_HEADER));
            throw new ServletException("private exception message");
        })).isInstanceOf(ServletException.class);

        assertThat(MDC.get(HttpLoggingFilter.MDC_REQUEST_ID)).isNull();
    }
}
