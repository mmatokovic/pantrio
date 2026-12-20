#!/bin/sh
set -eu

fail() {
  printf 'Pantrio Render pilot: %s\n' "$1" >&2
  exit 78
}

[ "${SPRING_PROFILES_ACTIVE:-}" = "supabase,production-supabase-auth" ] ||
  fail 'SPRING_PROFILES_ACTIVE must be supabase,production-supabase-auth'
[ -f /app/production-profiles-present ] ||
  fail 'This artifact does not contain both PostgreSQL/Supabase and production Supabase Auth support'

case "${PANTRIO_DB_HOST:-}" in
  *[!A-Za-z0-9.-]*) fail 'PANTRIO_DB_HOST must be a Supabase host without a scheme, port or query' ;;
  *.supabase.co|*.pooler.supabase.com) ;;
  *) fail 'PANTRIO_DB_HOST must be a Supabase direct or session pooler hostname' ;;
esac
[ -n "${PANTRIO_DB_USER:-}" ] && [ -n "${PANTRIO_DB_PASS:-}" ] ||
  fail 'PANTRIO_DB_USER and PANTRIO_DB_PASS are required'
[ -n "${PANTRIO_DB_CA_CERT:-}" ] && [ -r "$PANTRIO_DB_CA_CERT" ] && [ -s "$PANTRIO_DB_CA_CERT" ] ||
  fail 'PANTRIO_DB_CA_CERT must name a readable, nonempty mounted CA certificate'

if [ "$#" -eq 1 ] && [ "$1" = migrate ]; then
  exec java -jar /app/app.jar migrate
fi
[ "$#" -eq 0 ] || fail 'The only supported command argument is migrate'

[ "${PANTRIO_BATCH_JOB_ENABLED:-}" = false ] || fail 'Scheduled batch must be disabled'
[ "${SPRING_LIQUIBASE_ENABLED:-}" = false ] || fail 'Migrate separately before starting the service'
[ -n "${PANTRIO_MOBILE_SUPABASE_ISSUER:-}" ] &&
[ -n "${PANTRIO_MOBILE_SUPABASE_JWK_SET_URI:-}" ] &&
[ -n "${PANTRIO_MOBILE_SUPABASE_ALLOWED_SUBJECTS:-}" ] || fail 'Supabase Auth HTTPS issuer, JWKS and allowed pilot user UUIDs are required'
case "$PANTRIO_MOBILE_SUPABASE_ISSUER" in
  https://*/auth/v1) ;;
  *) fail 'Supabase Auth issuer must be an HTTPS URL ending in /auth/v1' ;;
esac
[ "$PANTRIO_MOBILE_SUPABASE_JWK_SET_URI" = "$PANTRIO_MOBILE_SUPABASE_ISSUER/.well-known/jwks.json" ] ||
  fail 'Supabase Auth JWKS must match the configured issuer'
[ -n "${PANTRIO_USER_PASSWORD:-}" ] && [ -n "${PANTRIO_PROMETHEUS_PASSWORD:-}" ] ||
  fail 'Generated legacy and operational passwords must be present (neither enables public Basic inventory)'
exec java -jar /app/app.jar
