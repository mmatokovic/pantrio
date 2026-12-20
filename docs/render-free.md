# Render Free pilot

This is a repository-only pilot for the Pantrio HTTP API. The Blueprint declares one Free Docker web service in Frankfurt, no Render database, disk, scheduler, or worker, and automatic deployments off. Supabase remains the database. Creating or syncing a Blueprint is a separate operator action and can start the initial build or deployment even when subsequent automatic deploys are off. Do not apply it until the prerequisites below are met.

[Render Free web services](https://render.com/docs/free) sleep after 15 minutes without inbound traffic and incur a cold start. The [Free instance](https://render.com/pricing) has 512 MB RAM. This repo configures a 224 MB maximum Java heap, bounded Tomcat threads and a four-connection maximum DB pool as a starting point, not verified production capacity. Measure total container RSS, heap headroom, cold readiness and repeated calls at 512 MB before inviting users. Scheduled enrichment stays off; do not use traffic tricks to bypass the sleep policy. Keep the one service on the Free instance type and monitor included runtime and build usage. Do not add a worker or a second datastore. A Free instance is not a guarantee of a $0 bill: outbound DB traffic can contribute to included bandwidth usage, and Render may bill for excess bandwidth or build minutes if a payment method is on file. Review [Render bandwidth and build pipeline limits](https://render.com/docs/free#bandwidth-and-build-pipeline) before activating; this setup does not change billing.

## Before the first deploy

1. Merge the PostgreSQL/Supabase backend and production OIDC backend changes ([#79](https://github.com/mmatokovic/pantrio/pull/79), [#80](https://github.com/mmatokovic/pantrio/pull/80), with [#78](https://github.com/mmatokovic/pantrio/pull/78) as the JDBC layout prerequisite). Merge this repository-only pilot separately. Use the resulting reviewed main commit; this Docker image refuses to start without both backend features. Do not expose the legacy Basic inventory profile.
2. Provision and verify a production HTTPS OIDC issuer (not the development Keycloak realm). Configure the same-origin HTTPS JWKS endpoint, expected audience, and the mobile client's scope and PKCE. The issuer is not provisioned by this setup. See [mobile identity](mobile-identity.md). The first public slice supports only bearer-authenticated product reads (`GET /api/v2/products/{barcode}`, `pantrio.product.read`). Storage, household and stock routes remain closed even with a Basic login.
3. Follow the [PostgreSQL runbook](postgresql.md) to provision the private, unexposed `pantrio` schema and separate migration/runtime roles. Copy the dashboard-provided Supabase CA file privately. Use a Supabase direct hostname on 5432 where reachable, or its IPv4 **session** pooler with the appropriate role suffix. Do not use the transaction pooler or a password in the URI. The `supabase` profile uses `sslmode=verify-full`. Android calls Pantrio, not Supabase.
4. [Render pre-deploy commands](https://render.com/docs/deploys#pre-deploy-command) are not available on Free. Before starting the HTTP service, build the exact reviewed source commit and run the packaged migration once from a secure machine or authorized release job using the migration role. Supply `SPRING_PROFILES_ACTIVE=supabase,production-oidc`, `PANTRIO_DB_HOST`, `PANTRIO_DB_USER` and `PANTRIO_DB_PASS` via a protected, untracked environment file. Do not upload migration credentials to Render. With the Supabase CA file path supplied to Docker as a read-only mount:

```bash
docker build --file Dockerfile.render --tag pantrio:render-pilot .
docker run --rm --env-file "$PANTRIO_MIGRATION_ENV" \
  --env PANTRIO_DB_CA_CERT=/etc/secrets/supabase-root.crt \
  --mount "type=bind,src=$SUPABASE_CA_FILE,dst=/etc/secrets/supabase-root.crt,readonly" \
  pantrio:render-pilot migrate
```

Check exit status and grant the runtime privileges from the database runbook. Do not continue on a migration failure. The runtime has Liquibase disabled.

## Operator-only activation

In [Render's Blueprint setup](https://render.com/docs/infrastructure-as-code), review the plan and all resources before approving. Supply the **runtime** login and OIDC settings to the `sync: false` variables. In the service's **Environment → Secret Files**, add the CA as `supabase-root.crt`; [Render mounts it at](https://render.com/docs/configure-environment-variables) `/etc/secrets/supabase-root.crt`. Do not insert the certificate contents, passwords, user accounts or project-specific hostnames into this repo. Confirm the runtime can read the mounted file before opening traffic. The generated legacy and metrics passwords only satisfy the existing application beans; this pilot exposes neither Basic inventory nor Prometheus.

For releases, deploy the reviewed commit manually. Verify the readiness endpoint checks both process readiness and database connectivity, denial of anonymous product and Basic inventory calls, and one authenticated product lookup against actual staging infrastructure; monitor memory and startup delays. Do not announce a public link until these checks pass. To stop the pilot, suspend the service before changing any database access.

This source-build pilot deliberately does not publish to a registry. Render rebuilds the reviewed commit, so CI and Render builds are **not guaranteed to be the same image digest**. The separately documented CI-tested image archive and immutable digest handoff remain unchanged for environments that require deploy-the-tested-image. The Render pilot CI verifies source packaging and missing-configuration refusal; it does not operate a hosted Render service or verify live TLS, memory, or Keycloak.
