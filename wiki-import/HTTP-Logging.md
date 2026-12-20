# Application logs

Pantrio writes Spring Boot ECS JSON to stdout by default. Let the container or log collector manage retention; the app does not write a rolling log file. Start with `SPRING_PROFILES_ACTIVE=local` for Spring Boot's human-readable console output.

| Field | Meaning |
| --- | --- |
| `service.name`, `service.version`, `log.level` | Service and severity |
| `http.request.id` | Validated `X-Request-Id` or a generated UUID, echoed on the response |
| `trace.id`, `span.id` | Micrometer trace context on HTTP events when active |
| `http.request.method`, `http.route`, `http.response.status_code` | Method, MVC route template, and response status |
| `event.duration` | Elapsed nanoseconds; outbound timing stops when response headers arrive |
| `error.code` | Fixed provider failure reason, such as `UNREACHABLE` or `CAPACITY` |

The request filter keeps the caller's request ID only if it is 1–64 ASCII letters, digits, dots, underscores or hyphens. Don't put secrets or personal data in request IDs. Missing routes are logged as `unmatched`, not as raw paths. The default exclusions (actuator and Swagger/OpenAPI) match context-relative routes and their child paths only.

Application HTTP events omit query strings, credentials, headers, and request and response bodies. Provider failures expose a fixed category rather than retaining the original HTTP exception, which may contain the upstream response body. Unexpected internal request failures retain the exception type and source location, without logging the original exception message. Framework startup diagnostics are separate.
