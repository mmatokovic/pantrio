package dev.mmatokovic.pantrio.infra.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestClientRequestLoggerShould {

    @Mock
    private ClientHttpRequestExecution execution;

    @Mock
    private ClientHttpResponse response;

    @Test
    void returnTheOriginalResponseWithoutReadingItsBodyOrLoggingTheFullUri() throws Exception {
        var request = new MockClientHttpRequest(HttpMethod.POST, URI.create("https://upstream.example/private-path?key=private-query"));
        var body = "private-request-body".getBytes(StandardCharsets.UTF_8);
        when(execution.execute(request, body)).thenReturn(response);
        when(response.getStatusCode()).thenReturn(HttpStatus.BAD_REQUEST);

        var logger = (Logger) LoggerFactory.getLogger(RestClientRequestLogger.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThat(new RestClientRequestLogger().intercept(request, body, execution)).isSameAs(response);
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("HTTP outbound response headers received");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.key)
                    .containsExactly("event.action", "http.request.method", "server.address", "http.response.status_code", "event.outcome", "event.duration");
                assertThat(event.getKeyValuePairs()).extracting(pair -> pair.value).startsWith("http.client.request", "POST", "upstream.example", 400);
            });
            verifyNoMoreInteractions(execution, response);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
