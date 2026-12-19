package dev.mmatokovic.pantrio.infra.logging;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

@Slf4j
public final class RestClientRequestLogger implements ClientHttpRequestInterceptor {

    @Override
    public @NonNull ClientHttpResponse intercept(@NonNull HttpRequest request,
                                                 byte @NonNull [] body,
                                                 @NonNull ClientHttpRequestExecution execution) throws IOException {
        var startNanos = System.nanoTime();
        try {
            var response = execution.execute(request, body);
            try {
                var status = response.getStatusCode();
                var event = status.is5xxServerError() ? log.atError() : status.is4xxClientError() ? log.atWarn() : log.atInfo();
                event
                    .addKeyValue("server.address", request.getURI().getHost())
                    .addKeyValue("http.status_code", status.value())
                    .addKeyValue("event.duration", System.nanoTime() - startNanos)
                    .log("HTTP {} outbound response headers received", request.getMethod());
                return response;
            } catch (IOException | RuntimeException e) {
                response.close();
                throw e;
            }
        } catch (IOException | RuntimeException e) {
            log.atWarn()
                .addKeyValue("server.address", request.getURI().getHost())
                .addKeyValue("event.duration", System.nanoTime() - startNanos)
                .addKeyValue("error.type", e.getClass().getName())
                .log("HTTP {} outbound request failed", request.getMethod());
            throw e;
        }
    }
}
