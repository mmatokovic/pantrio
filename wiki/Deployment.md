# Release and operations

## Trunk-based builds and releases

`main` is the only integration and release branch. Use short-lived branches and pull requests with green
CI, then merge back to `main`. Do not keep a separate `develop` branch or cut a long-lived release branch.
Ordinary PR builds and pushes to `main` use the Maven Wrapper (3.10.3) and default reactor revision
`0.0.1-SNAPSHOT`; no Maven 4 upgrade is required. The root POM owns `${revision}`, module parent references
use that same expression, and reactor dependencies use `${project.version}`. Maven installs consumable
POMs with the generated versions resolved rather than writing unresolved placeholders.

Run `./mvnw clean verify` for the default build. Locally, `./mvnw -Drevision=1.2.3 clean verify` verifies
a version override without publishing or deploying anything. The release handoff in GitHub is manual on
`main`; tags and other branches are not release inputs or deployment triggers.

CI packages and scans one exact image, then smoke-tests it against Oracle and PostgreSQL. It labels the image with the packaged
application version and source commit. It does not publish to a registry or deploy.
An authorized release pipeline should publish the successfully tested artifact once and record the full
`registry/repository@sha256:…` reference, source commit, and deployment configuration revision. Promote
that digest unchanged through environments: do not rebuild or deploy a floating tag. Keep deploy-specific
values and credentials outside the image. Keep the prior image digest and config revision for rollback.
The Docker Compose file in this repo is a development setup, not a production deployment manifest.

### Handoff from CI

Run **CI** manually on `main` with a stable **release_version** such as `1.2.3` and **retain_image** enabled.
The version is optional if you do not retain an image: leave it empty for a snapshot build, or provide it
without retention to test a specific release version. A handoff without a version, or a release version
on a non-`main` ref, fails before packaging. The build, scan, migration, Oracle API and in-flight shutdown
checks use the same image. A successful handoff offers `pantrio-image-<version>-<commit>` for three days.
Regular pushes and pull requests do not retain image archives. CI adds no registry credentials and never
publishes or deploys.

Download and unpack the artifact, then verify the archive and loaded image before tagging it:

```bash
sha256sum --check pantrio-image.tar.gz.sha256
docker image load --input pantrio-image.tar.gz
test "$(docker image inspect --format '{{.Id}}' pantrio:ci)" = "$(cat image-id.txt)"
test "$(docker image inspect --format '{{index .Config.Labels "org.opencontainers.image.revision"}}' pantrio:ci)" = "$(cat source-revision.txt)"
test "$(docker image inspect --format '{{index .Config.Labels "org.opencontainers.image.version"}}' pantrio:ci)" = "$(cat version.txt)"
```

An authorized publishing operator can then tag the verified local image with the approved registry's
repository and a unique revision tag, push it once, and record the registry's resulting digest:

```bash
release_tag="${PANTRIO_REGISTRY_REPOSITORY}:$(cat version.txt)-$(cat source-revision.txt)"
docker image tag pantrio:ci "$release_tag"
docker image push "$release_tag"
docker buildx imagetools inspect "$release_tag"
```

Record the registry digest, not `image-id.txt`: the latter identifies the locally loaded image and
is not the registry manifest digest. Do not start a publish after failed verification.

See [PostgreSQL and Supabase deployment](PostgreSQL.md) to choose PostgreSQL instead of the default Oracle profile.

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
upgrade, follow the [sequence runbook](Oracle-Sequence-Upgrade.md).

## Health, shutdown and logs

- Liveness: `GET /actuator/health/liveness` depends only on the process state. Do not add Oracle,
  OpenFoodFacts or OTLP connectivity to liveness.
- Readiness: `GET /actuator/health/readiness` checks that the process accepts traffic and can connect
  to Oracle. Remove unhealthy replicas from traffic; do not restart them merely because Oracle is down.
  The image's Docker health check tests readiness. On an orchestrator configure liveness separately
  and give startup time for the configured boot/migration path.
- Send `SIGTERM` for orderly shutdown. The 125-second Compose grace period covers up to 60 seconds for
  web shutdown, 5 seconds for the batch submission barrier, 55 seconds for batch drain, and 5 seconds
  of margin. CI sends a real `SIGTERM` during a held test lookup and verifies the completed batch and
  enriched item directly in Oracle after the application exits.
- Collect standard output with the container runtime. Pantrio does not create or rotate log files.

## Rollback

If a rollout fails, stop sending traffic to it and redeploy the previous recorded image digest and
configuration revision only if they work with the current database schema. Rolling back an image never
rolls back Oracle or Liquibase changes. If the schema is incompatible, keep writers stopped and use the
approved recovery or roll-forward plan. Check readiness and an authenticated inventory read before
restoring traffic.
