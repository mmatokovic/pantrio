#!/usr/bin/env bash
set -euo pipefail

suffix="${GITHUB_RUN_ID:-local}-${GITHUB_RUN_ATTEMPT:-1}"
network="pantrio-pg-smoke-$suffix"
database="$network-db"
application="$network-app"
image="${1:-pantrio:ci}"

cleanup() {
  result=$?
  if (( result != 0 )); then
    docker logs --tail 100 "$application" 2>/dev/null || true
    docker logs --tail 60 "$database" 2>/dev/null || true
  fi
  docker rm -f "$application" "$database" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
}
trap cleanup EXIT

docker network create "$network" >/dev/null
docker run --detach --name "$database" --network "$network" \
  --env POSTGRES_PASSWORD=dev-pg-admin-smoke postgres:17 >/dev/null
for attempt in {1..60}; do
  if docker exec "$database" pg_isready -h 127.0.0.1 -U postgres >/dev/null; then break; fi
  if (( attempt == 60 )); then echo 'PostgreSQL never became ready' >&2; exit 1; fi
  sleep 1
done

docker exec -i "$database" psql -U postgres -v ON_ERROR_STOP=1 <<'SQL'
CREATE ROLE pantrio_migrator LOGIN PASSWORD 'dev-pg-migrator-smoke';
CREATE ROLE pantrio_runtime LOGIN PASSWORD 'dev-pg-runtime-smoke';
CREATE ROLE anon NOLOGIN;
CREATE ROLE authenticated NOLOGIN;
CREATE ROLE service_role NOLOGIN;
CREATE SCHEMA pantrio AUTHORIZATION pantrio_migrator;
REVOKE ALL ON SCHEMA pantrio FROM PUBLIC;
GRANT USAGE ON SCHEMA pantrio TO pantrio_runtime;
SQL

url="jdbc:postgresql://$database:5432/postgres?sslmode=disable"
migrate() {
  timeout 120 docker run --rm --network "$network" \
  --env SPRING_PROFILES_ACTIVE=postgresql --env "PANTRIO_DB_URL=$url" \
  --env PANTRIO_DB_USER=pantrio_migrator --env PANTRIO_DB_PASS=dev-pg-migrator-smoke \
  --env SPRING_LIQUIBASE_ENABLED=false "$image" migrate
}
migrate
migrate

docker exec -i "$database" psql -U postgres -v ON_ERROR_STOP=1 <<'SQL'
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA pantrio TO pantrio_runtime;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA pantrio TO pantrio_runtime;
REVOKE ALL ON TABLE pantrio.databasechangelog, pantrio.databasechangeloglock FROM pantrio_runtime;
DO $$
BEGIN
 IF EXISTS (SELECT FROM information_schema.tables WHERE table_schema = 'public')
    OR (SELECT COUNT(*) FROM pg_sequences WHERE schemaname = 'pantrio'
        AND sequencename IN ('items_seq', 'storage_seq', 'item_instance_seq') AND increment_by = 50) <> 3
 THEN
   RAISE EXCEPTION 'Wrong schema or sequence allocations';
 END IF;
 IF has_schema_privilege('pantrio_runtime', 'pantrio', 'CREATE')
    OR has_table_privilege('pantrio_runtime', 'pantrio.databasechangelog', 'SELECT')
 THEN
   RAISE EXCEPTION 'Runtime grants include migration privileges';
 END IF;
END $$;
SQL

docker run --detach --name "$application" --network "$network" --publish 127.0.0.1::8080 \
  --env SPRING_PROFILES_ACTIVE=postgresql --env "PANTRIO_DB_URL=$url" \
  --env PANTRIO_DB_USER=pantrio_runtime --env PANTRIO_DB_PASS=dev-pg-runtime-smoke \
  --env PANTRIO_USER_PASSWORD=dev-pg-api-smoke --env PANTRIO_PROMETHEUS_PASSWORD=dev-pg-prom-smoke \
  --env SPRING_LIQUIBASE_ENABLED=false --env PANTRIO_BATCH_JOB_ENABLED=false \
  --env PANTRIO_OPENFOODFACTS_HOST=http://127.0.0.1:1 \
  --env OTEL_EXPORTER_OTLP_ENDPOINT=http://127.0.0.1:1 \
  --env MANAGEMENT_TRACING_EXPORT_ENABLED=false --env MANAGEMENT_OTLP_METRICS_EXPORT_ENABLED=false \
  "$image" >/dev/null
endpoint="http://$(docker port "$application" 8080/tcp)"
for attempt in {1..120}; do
  if curl --silent --fail --max-time 2 "$endpoint/actuator/health/readiness" | jq -e '.status == "UP"' >/dev/null; then break; fi
  if (( attempt == 120 )); then echo 'Packaged PostgreSQL application never became ready' >&2; exit 1; fi
  sleep 1
done
curl --silent --show-error --fail --max-time 5 --user user:dev-pg-api-smoke \
  --header 'Content-Type: application/json' --data '{"name":"Packaged PostgreSQL pantry"}' \
  "$endpoint/api/v2/storages" | jq -e '.id > 0 and .name == "Packaged PostgreSQL pantry"' >/dev/null
printf 'Packaged PostgreSQL migration, restricted runtime, readiness and storage creation verified.\n'
