# Application logs

Pantrio writes Spring Boot ECS JSON to stdout by default. Let the container or log collector manage retention; the app does not write a rolling log file. Start with `SPRING_PROFILES_ACTIVE=local` for Spring Boot's human-readable console output.

| Field | Meaning |
| --- | --- |
| `service.name`, `service.version`, `log.level` | Service and severity |
| `http.request.id` | Validated `X-Request-Id` or a generated UUID, echoed on the response |
| `trace.id`, `span.id` | Micrometer trace context on all logs emitted with active trace context |
| `http.request.method`, `http.route`, `http.response.status_code` | Method, MVC route template, and response status |
| `event.action` | Stable event identifier distinguishing server requests from upstream client attempts |
| `event.outcome` | `failure` for an HTTP error or an escaped exception; `success` for a completed exchange below 400 |
| `event.duration` | Elapsed nanoseconds; outbound timing stops when response headers arrive |
| `error.code` | Fixed provider failure reason, such as `UNREACHABLE` or `CAPACITY` |

The request filter keeps the caller's request ID only if it is 1–64 ASCII letters, digits, dots, underscores or hyphens. Don't put secrets or personal data in request IDs. Missing routes are logged as `unmatched`, not as raw paths. The default exclusions (actuator and Swagger/OpenAPI) match context-relative routes and their child paths only.

Application HTTP events omit query strings, credentials, headers, and request and response bodies. Provider failures expose a fixed category rather than retaining the original HTTP exception, which may contain the upstream response body. Unexpected internal request failures retain the exception type and source location, without logging the original exception message. A handled server-side failure is part of the one inbound request event; each outbound interceptor invocation is a distinct event, with its own span when tracing is active; lower-level wire retries may share that invocation. Framework diagnostics are separate. Use the existing Hikari pool metrics for saturation and wait times. This change adds neither per-query tracing nor repository operation logs; SQL bind values are not application log fields.

The enrichment step emits one `batch.enrichment.step` summary with its execution ID, status and aggregate counts. Pantrio uses SLF4J for application logs; the Spring Boot OpenTelemetry starter and deployment configuration still control tracing and export. The Compose deployment's OTLP endpoint contract is unchanged. Logging does not send logs to OTLP or wait for a Collector, and omits trace IDs when no trace context exists.

## Optional inbound HTTP diagnostics

Off by default. To enable, set `PANTRIO_LOGGING_HTTP_DIAGNOSTICS=true` before starting the application, or set it in the Compose environment and recreate the app container. Set it back to `false` when done. The extra values appear on the existing inbound event:

- Item and storage list GET: effective numeric `pantrio.diagnostics.query.page` (zero-based) and `pantrio.diagnostics.query.size`, plus `pantrio.diagnostics.response.result_count`.
- Stock create and update: validated numeric `pantrio.diagnostics.request.quantity` and returned `pantrio.diagnostics.response.quantity`. If validation fails before the controller, neither value is recorded.

This never copies a raw query, arbitrary parameter, sort expression, request or response body, expiry date, names, credentials or other free text. It uses only selected values already parsed by MVC or returned by the use case, without buffering or serializing payloads. Outbound/provider logging is unchanged. Treat stock quantities as operational data when deciding who can access logs.
