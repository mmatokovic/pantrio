# PostgreSQL and Supabase deployment

Pantrio uses one database per process. Existing Compose and no-profile starts use Oracle; those change sets and their history are unchanged. Activate `postgresql` for standalone PostgreSQL 17 development or `supabase` for production connection defaults. The modes do not synchronize or transfer existing Oracle data.

## Create a private schema

Have the database operator create separate non-superuser login roles `pantrio_migrator` and `pantrio_runtime`. Set their passwords through the approved secret workflow, not in this file, shell history, URLs, application logs, or Android. Under an administrator role with the needed privileges:

```sql
CREATE SCHEMA pantrio AUTHORIZATION pantrio_migrator;
REVOKE ALL ON SCHEMA pantrio FROM PUBLIC;
GRANT USAGE ON SCHEMA pantrio TO pantrio_runtime;
```

Leave `pantrio` out of the Supabase Data API exposed schemas and do not grant Supabase Data API roles access. Android connects to the Spring HTTP API only, not the database. This profile does not enable Supabase Auth or implement household authorization.

## Backend settings

| Setting | Standalone PostgreSQL | Supabase |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `postgresql` | `supabase` |
| Connection | `PANTRIO_DB_URL` (full JDBC PostgreSQL URL) | `PANTRIO_DB_HOST` from the dashboard **Connect** panel; the profile constructs a JDBC URL on **5432** for `postgres` |
| Credentials | `PANTRIO_DB_USER` / `PANTRIO_DB_PASS` | Same; direct uses the custom role, session pooler uses `<role>.<project-ref>` |
| TLS | Set the JDBC SSL mode appropriate to your environment | Mount the dashboard's database CA in the container; `PANTRIO_DB_CA_CERT` is the absolute mounted path. The profile uses `sslmode=verify-full`. |
| Pool | Shared application defaults | `PANTRIO_DB_POOL_SIZE`, default 8 **per running replica**, subject to server and Supavisor limits |

Prefer [Supabase direct connections](https://supabase.com/docs/guides/database/connecting-to-postgres) from an IPv6-capable backend; use the **session pooler** on 5432 from IPv4-only infrastructure. Do not use the transaction pooler on 6543 for the JDBC application. Follow [Supabase SSL enforcement](https://supabase.com/docs/guides/platform/ssl-enforcement) for CA rotation. The PostgreSQL driver opens every Pantrio connection in schema `pantrio`; Hibernate validates and Liquibase owns DDL.

## One-off migration then restricted runtime

1. Run the packaged image's `migrate` command with the selected profile, CA and **migrator** login. It runs Liquibase only; an invalid migration must block a rollout. The Supabase profile disables startup migrations, but the explicit command still enables them.
2. As the migration owner/operator after the migration, grant runtime DML. Review and reapply when a release creates additional tables or sequences. The app does not need Liquibase metadata.

```sql
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA pantrio TO pantrio_runtime;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA pantrio TO pantrio_runtime;
REVOKE ALL ON TABLE pantrio.databasechangelog, pantrio.databasechangeloglock FROM pantrio_runtime;
```

3. Start the server with the **runtime** login and `SPRING_LIQUIBASE_ENABLED=false`. The app and job operations use that one active datasource. Readiness includes database connectivity. Test a read, a stock write and scheduled/manual job behavior in a staging environment before promotion.

The disposable PostgreSQL 17 checks exercise CRUD, constraints, Quartz and Batch and the packaged application/migration with distinct CI roles. They do not prove access to a hosted Supabase instance or perform any live migration.
