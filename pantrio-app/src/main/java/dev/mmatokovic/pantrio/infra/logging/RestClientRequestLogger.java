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
                var event = HttpLoggingUtils.eventForStatus(log, status.value());
                event
                    .addKeyValue("event.action", "http.client.request")
                    .addKeyValue("http.request.method", request.getMethod().name())
                    .addKeyValue("server.address", request.getURI().getHost())
                    .addKeyValue("http.response.status_code", status.value())
                    .addKeyValue("event.outcome", status.isError() ? "failure" : "success")
                    .addKeyValue("event.duration", System.nanoTime() - startNanos)
                    .log("HTTP outbound response headers received");
                return response;
            } catch (IOException | RuntimeException e) {
                response.close();
                throw e;
            }
        } catch (IOException | RuntimeException e) {
            log.atWarn()
                .addKeyValue("event.outcome", "failure")
                .addKeyValue("event.action", "http.client.request")
                .addKeyValue("http.request.method", request.getMethod().name())
                .addKeyValue("server.address", request.getURI().getHost())
                .addKeyValue("event.duration", System.nanoTime() - startNanos)
                .addKeyValue("error.type", e.getClass().getName())
                .log("HTTP outbound request failed");
            throw e;
        }
    }
}
