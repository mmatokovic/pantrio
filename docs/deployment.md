# Release and operations

## Build and promote

Build and test the executable JAR with `./mvnw clean verify`, then build the image from that artifact:

```bash
docker build --label "org.opencontainers.image.revision=$(git rev-parse HEAD)" --tag pantrio:release .
```

CI builds, scans and smoke-tests the same image against Oracle. It does not publish to a registry or deploy.
An authorized release pipeline should publish the successfully tested artifact once and record the full
`registry/repository@sha256:…` reference, source commit, and deployment configuration revision. Promote
that digest unchanged through environments: do not rebuild or deploy a floating tag. Keep deploy-specific
values and credentials outside the image. Keep the prior image digest and config revision for rollback.
The Docker Compose file in this repo is a development setup, not a production deployment manifest.

## One-off migrations

Run one migration job with the candidate image and the target database configuration before starting the
new web/batch processes. The `migrate` argument starts only the datasource and Liquibase, uses the packaged
changelog and closes the context after completion. A failed migration returns a nonzero process status.
The command enables Liquibase even if the deploy env file has `SPRING_LIQUIBASE_ENABLED=false`.

An equivalent stand-alone Docker invocation, assuming `PANTRIO_IMAGE` is the recorded digest reference,
`PANTRIO_ENV` points to the deploy's protected environment file, and `PANTRIO_NETWORK` reaches its Oracle database:

```bash
docker run --rm --env-file "$PANTRIO_ENV" --network "$PANTRIO_NETWORK" "$PANTRIO_IMAGE" migrate
```

Require a zero exit status before enabling traffic. For ordinary deployed replicas use the same image and
set `SPRING_LIQUIBASE_ENABLED=false`; local and test startup still migrate by default. A schema upgrade
which is not compatible with running writers needs a maintenance window. For the pooled Oracle sequence
upgrade, follow the [sequence runbook](oracle-sequence-upgrade.md).

## Health, shutdown and logs

- Liveness: `GET /actuator/health/liveness` depends only on the process state. Do not add Oracle,
  OpenFoodFacts or OTLP connectivity to liveness.
- Readiness: `GET /actuator/health/readiness` checks that the process accepts traffic and can connect
  to Oracle. Remove unhealthy replicas from traffic; do not restart them merely because Oracle is down.
  The image's Docker health check tests readiness. On an orchestrator configure liveness separately
  and give startup time for the configured boot/migration path.
- Send `SIGTERM` for orderly shutdown. Allow up to 60 seconds for web shutdown and 55 seconds for batch
  drain, plus a margin; local Compose allows 125 seconds before forcibly stopping the container.
- Collect standard output with the container runtime. Pantrio does not create or rotate log files.

## Rollback

If a rollout fails, stop sending traffic to it and redeploy the previous recorded image digest and
configuration revision only if they work with the current database schema. Rolling back an image never
rolls back Oracle or Liquibase changes. If the schema is incompatible, keep writers stopped and use the
approved recovery or roll-forward plan. Check readiness and an authenticated inventory read before
restoring traffic.
