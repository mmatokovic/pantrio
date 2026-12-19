package dev.mmatokovic.pantrio.infra.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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
        MDC.put("request.id", "parent-42");
        try {
            filter.doFilter(request, response, (actualRequest, actualResponse) -> {
                assertThat(actualRequest).isSameAs(request);
                assertThat(actualResponse).isSameAs(response);
                assertThat(MDC.get("request.id")).isEqualTo("request-42");
                actualRequest.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/items/{id}");
                response.setStatus(400);
                actualResponse.getWriter().write("private-response-body");
            });

            assertThat(response.getHeader("X-Request-Id")).isEqualTo("request-42");
            assertThat(response.getContentAsString()).isEqualTo("private-response-body");
            assertThat(MDC.get("request.id")).isEqualTo("parent-42");
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("HTTP POST request completed");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key)
                    .containsExactly("http.route", "http.status_code", "event.duration");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.value)
                    .startsWith("/api/v1/items/{id}", 400);
            });
        } finally {
            MDC.remove("request.id");
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
