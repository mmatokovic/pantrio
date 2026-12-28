# Pantrio

Spring Boot backend for Pantrio, a household inventory app for tracking groceries, storage locations and expiry dates, and reducing food waste.

This repository provides a REST API with CQRS at the API level, separating commands (writes) from queries (reads). Try it locally through Swagger UI.

## Project structure

- `pantrio-app` is the only deployable: Spring Boot, REST, Oracle and Liquibase startup, logging and the OpenFoodFacts adapter.
- `pantrio-batch` contains job management, Quartz scheduling and the Spring Batch enrichment job. It is a library, not a second application.
- `pantrio-domain` owns Pantrio’s canonical data model, shared by the API application and the batch job.
- `pantrio-liquibase` packages schema changes under `db/changelog`. The app runs them on startup or via `migrate`.
- `pantrio-architecture-tests` checks the application and its libraries. Run `./mvnw -pl pantrio-architecture-tests -am test` from the root.

The app produces a plain JAR for architecture tests and an executable `-exec.jar` for Docker and local runs.
Dependencies point from app to batch, domain and Liquibase, and from batch to domain. The existing API, schema history,
Quartz identities and schedule configuration are unchanged.

### Canonical data model

`Item` is the catalog entry, `Storage` is the location, and `Instance` is the stock of an item at that location, with its quantity and optional expiry date. `Product` is the normalized product lookup result, not a stored item. The OpenFoodFacts adapter maps its provider payload to `Product`; API-facing DTOs define the public contract and are distinct from the entities.

The model is canonical **within Pantrio**, not a shared schema for other services. The module also contains the repository contracts and some API DTOs today, and its persisted entities use JPA. Canonical describes ownership of the data definitions, not a claim that the module is framework-free.

## Running locally

Install JDK 25 and Docker with the Compose plugin. Run the commands from the repository root.

### Run the JVM on the host

```bash
docker compose -f docker/compose.yaml up -d --wait oracle-db zipkin otel-collector
cp .env.example .env.local
# Set PANTRIO_USER_PASSWORD and PANTRIO_PROMETHEUS_PASSWORD in .env.local.
set -a
. ./.env.local
set +a
./mvnw -DskipTests package
java -jar pantrio-app/target/pantrio-*-exec.jar
```

For an IDE run, import the root Maven project, run `PantrioApplication` in `pantrio-app`, and load the same environment
variables. The sample config uses `localhost`. Swagger UI is at `http://localhost:8080/swagger-ui.html`.

### Run the app in Docker Compose

Use a fresh shell without the host JVM environment sourced. The Dockerfile packages an existing Maven JAR.

```bash
./mvnw -DskipTests package
docker compose -f docker/compose.yaml up -d --build --wait
```

The Compose defaults are for local development only. When enabled in the local Compose configuration, Swagger UI is at `http://localhost:8081/swagger-ui.html`.
Set `PANTRIO_BATCH_JOB_ENABLED=false` before starting Compose to disable scheduled enrichment.

### Verify the build

```bash
./mvnw clean verify   # build, Checkstyle, Error Prone, unit + ArchUnit tests, Oracle integration tests
```

## Deployment

Browse the [documentation index](wiki/Home.md) for all backend guides.

See the [release and operations guide](wiki/Deployment.md) for image promotion, one-off migrations, health probes,
and rollback. Local development still runs Liquibase on application startup.

## Security verification

See the [OWASP ASVS evidence and deployment prerequisites](SECURITY-VERIFICATION.md) before exposing the service beyond a trusted network.

## HTTP logging

Logs go to standard output in every environment: ECS JSON by default, readable text with the `local` profile.
The container platform owns routing and retention. See [Logging](wiki/HTTP-Logging.md) for field meanings and privacy rules.
HTTP logs record the method, matched route (or `unmatched`), status and duration for inbound requests,
and the upstream hostname, status and time to response headers for outbound calls. Durations use nanoseconds.
Inbound responses include `X-Request-Id` for correlation on logged routes. HTTP logs do not capture bodies,
headers, query strings or raw URLs. The former `pantrio.logging.http.max-body-bytes` and
`pantrio.logging.http.excluded-headers` settings are no longer used.

## Endpoints

Endpoints are versioned in the path (`/api/v1/...`, `/api/v2/...`, Spring Framework 7 API versioning); an unsupported version, or a path that does not exist in that version, answers 400. v2 is v1 with two differences: `PUT /api/v2/items/{id}` replaces the whole item (omitted optional fields are cleared, v1 keeps them; both versions require `name`), and `GET /pull/{barcode}` is gone (use `/products/{barcode}`). An unknown `sort` property answers 400. When enabled for local development, Swagger UI is at `/swagger-ui.html` and the OpenAPI document at `/v3/api-docs`. Both are off in the default application configuration. All endpoints need HTTP Basic auth as `user` / `PANTRIO_USER_PASSWORD` (role ADMIN): no credentials answer 401, the `prometheus` user (role METRICS, `/actuator/prometheus` only) answers 403. An update that races another one answers 409. The top-level `/items` and `/storages` lists return at most 100 entries per page (`size` above that is capped). Errors are `{"status", "message", "errors": [{"field", "detail"}]}` (`ErrorResponse`).

| Method | Path | Success | Errors | What it does |
|---|---|---|---|---|
| GET | `/api/v1/items` | 200 | | Page of items (`page`, `size`, `sort`) |
| POST | `/api/v1/items` | 201 | 400, 409 | Create an item |
| GET | `/api/v1/items/{id}` | 200 | 404 | One item |
| PUT | `/api/v1/items/{id}` | 200 | 400, 404, 409 | Update an item (v1: only given fields; v2: full replace) |
| DELETE | `/api/v1/items/{id}` | 204 | 404, 409 | Delete an item (409 while it is stocked) |
| GET | `/api/v1/storages` | 200 | | Page of storages |
| POST | `/api/v1/storages` | 201 | 400, 409 | Create a storage |
| GET | `/api/v1/storages/{id}` | 200 | 404 | One storage |
| PUT | `/api/v1/storages/{id}` | 200 | 400, 404 | Update a storage |
| DELETE | `/api/v1/storages/{id}` | 204 | 404, 409 | Delete a storage (409 while it holds stock) |
| POST | `/api/v1/storages/{storageId}/items` | 201 | 400, 404, 409 | Put an item into a storage |
| GET | `/api/v1/storages/{storageId}/items` | 200 | 404 | Stock of a storage |
| GET | `/api/v1/storages/{storageId}/items/{itemId}` | 200 | 404 | One stocked item |
| PUT | `/api/v1/storages/{storageId}/items/{itemId}` | 200 | 400, 404 | Change quantity / expiry date |
| DELETE | `/api/v1/storages/{storageId}/items/{itemId}` | 204 | 404 | Remove an item from a storage |
| GET | `/api/v1/products/{barcode}` | 200 | 404, 422, 502, 503 | Product from OpenFoodFacts (503 also when too many lookups run at once) |
| GET | `/api/v1/pull/{barcode}` | 200 | 404, 422, 502, 503 | Fetch a product from OpenFoodFacts (v1 only) |
| POST | `/api/v1/pull/job` | 202 | 409 | Start the item enrichment batch job in the background (409 while a run is in progress) |
| DELETE | `/api/v1/pull/job` | 202 | 409 | Stop the running job (409 when nothing runs) |
| PUT | `/api/v1/pull/job?cron=` | 200 | 400 | Reschedule the job (Quartz cron), returns the next fire time |
| PUT | `/api/v1/pull/job/state?state=` | 200 | 400 | `resume` or `pause` the job (case-insensitive) |
| GET | `/api/v1/pull/job` | 200 | | Quartz trigger state |

## Enrichment job operations

Scheduled and manual starts share a database admission lock. A competing manual request receives 409;
a competing Quartz trigger is skipped. Jobs that were already accepted can drain on a normal shutdown.
Allow enough platform grace for the HTTP shutdown phase (up to 60 seconds), finish submitting an already
admitted launch (up to 5 seconds), and drain the Batch worker (up to 55 seconds before database resources close).
If metadata submission hangs past its shutdown deadline or the platform ultimately kills the process,
use the abrupt-stop checks below; this is not a successful drain.

When first deploying this lock, stop all old batch-capable replicas and block manual job starts until the
new migration and application are in place. Old versions bypass the lock. Setting
`PANTRIO_BATCH_JOB_ENABLED=false` only disables Quartz scheduling, not the manual HTTP trigger.

An abrupt stop can leave a Batch execution in `STARTING`, `STARTED`, or `STOPPING`. Subsequent launches
intentionally stay blocked: elapsed time is not proof the old worker has stopped. Confirm that the worker
is dead and cannot resume, pause scheduled starts, and prevent manual starts while investigating.
Use an operator-controlled Spring Batch `JobOperator.recover(JobExecution)` procedure rather than updating
the metadata tables by hand. Verify the execution is no longer running, then enable launches again.
If recovery refuses the execution or the worker cannot be verified dead, leave admission blocked and
investigate before retrying. Already committed enrichment is not repeated by a new run.

## Author Information
[Mislav Matoković](https://github.com/mmatokovic)

## Helpful guides

- When commiting use style described here: https://cbea.ms/git-commit/

- This application is developed trying to follow following document: https://12factor.net/

- Interesting articles about pull requests: https://medium.com/@sam-cooper/i-merge-my-own-pull-requests-3001fe247be2
  and https://medium.com/better-programming/i-review-my-own-pull-requests-83f74937ccf8

- Guide how to name test classes and
  methods: https://www.codurance.com/publications/2014/12/13/naming-test-classes-and-methods <br>
  TDD methodology should be applied where possible, but not in strict mode.

- Why is having shared libraries (dependencies) hard to
  maintain: https://phauer.com/2016/dont-share-libraries-among-microservices/

- When updating dependency versions (Spring-related), it's useful to always check compatibility matrix.
  Example for version 4.1: https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html

***
