# Pantrio application security verification

Baseline: [OWASP ASVS 5.0.0](https://asvs.owasp.org/), Level 1. This is an evidence map, not certification or a declaration of conformance. The rows below cover all 70 requirements in the [pinned Level 1 catalog](https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/docs_en/OWASP_Application_Security_Verification_Standard_5.0.0_en.flat.json). A grouped status is not a claim that every control in the row passes. IDs below are under version `v5.0.0`.

| Status | Requirement IDs | Evidence or remaining work |
| --- | --- | --- |
| Source evidence (partial) | V1.2.1 V1.2.2 V1.2.4 | Jackson response serialization, parameterized Spring Data repositories and configured provider endpoint; complete call-site review remains open. |
| Source evidence (partial) | V2.1.1 V2.2.1 V2.2.2 V2.3.1 | OpenAPI constraints, Jakarta Validation, application/domain rules and database constraints; negative and workflow coverage is not exhaustive. |
| Source/test evidence (partial) | V3.4.2 V3.5.1 V3.5.3 V4.1.1 | CORS is not enabled. The write guard checks Fetch Metadata/Origin/Referer where present; documented REST methods and JSON errors are exercised. See browser requirement below. |
| Deployment-dependent | V3.4.1 V12.1.1 V12.2.1 V12.2.2 | Verify TLS policy, certificates, HSTS and proxy trust on the actual deployment. |
| Not applicable to current app scope | V3.3.1 V3.5.2 V4.4.1 V5.2.1 V5.2.2 V5.3.1 V5.3.2 | No application auth cookies, CORS preflight reliance, WebSocket service or uploaded/served file feature. Reassess after enabling extensions or adding a web client. |
| Gap | V6.1.1 V6.2.1 V6.3.1 | Rate limiting/alerting and password policy are not enforced or verified here. Require high-entropy credentials and deploy ingress throttling or approved identity controls before external exposure. |
| Scope: operator-provisioned | V6.2.2 V6.2.3 V6.2.4 V6.2.6 V6.2.7 V6.4.1 V6.4.2 | No application enrollment, password forms, activation/recovery or password-change UI; rotate secrets via the operator deployment workflow. Reassess if self-service identity is added. |
| Open | V6.2.5 V6.2.8 V6.3.2 | Named ADMIN and METRICS principals use provided secrets and an in-memory delegating encoder; verify accepted credential range and prevent reuse of development credentials. |
| Not applicable to current app scope | V7.2.1 V7.2.2 V7.2.3 V7.2.4 V7.4.1 V7.4.2 V9.1.1 V9.1.2 V9.1.3 V9.2.1 V10.4.1 V10.4.2 V10.4.3 V10.4.4 V10.4.5 | Current API uses stateless HTTP Basic, not application session tokens, JWT or an OAuth authorization server. |
| Source evidence (partial) | V8.1.1 V8.2.1 V8.3.1 | Spring Security filter chain applies ADMIN/METRICS rules server-side. This is a trusted-admin deployment, not a household membership authorization boundary. |
| Gap for multi-user rollout | V8.2.2 | Do not expose multiple independent households to the shared administrator identity. Require per-user authentication and test household/object authorization before that rollout. |
| Deployment-dependent | V11.3.1 V11.3.2 V11.4.1 | No application-owned cipher/key use identified in scoped review. Verify crypto policy of TLS, database and deployment dependencies separately. |
| Source evidence (partial) | V13.4.1 V14.2.1 V15.3.1 | Runtime Dockerfile selects packaged application files; auth uses headers, logs omit raw request values, DTOs limit returned fields. Verify exact deployed image/config and all sensitive endpoints independently. |
| Open | V14.3.1 | No application login session to clear. A browser can cache Basic credentials and retain rendered responses; verify client-side handling if browser access is enabled. |
| Gap | V15.1.1 V15.2.1 | CI publishes dependency, source and image scan findings. Require a reviewed remediation SLA/triage before calling this control verified; scan output is not a vulnerability-free attestation. |
| Unverified | V1.2.3 V1.2.5 V1.3.1 V1.3.2 V1.5.1 V3.2.1 V3.2.2 | Full review of render contexts, input-driven dynamic operations, parser configuration, response protections and optional UI supply chain is outstanding. Do not equate no finding with pass. |

## Deployment prerequisites

- Deploy on a trusted network behind TLS, not as internet-facing HTTP Basic. Configure rate limits and alerts at the trusted edge; verify HTTPS, HSTS and edge behavior in the target environment.
- Forwarding headers are ignored by default. If a trusted reverse proxy terminates TLS, set `SERVER_FORWARD_HEADERS_STRATEGY=framework` **only** after preventing direct backend access and configuring it to strip and replace incoming forwarding headers.
- Swagger UI and API docs are enabled by the local profile, not in the default deployment. Keep them off on public ingress. Production may explicitly enable them for a controlled internal use case. Management HTTP exposure defaults to health and Prometheus; the latter requires the METRICS role.
- The [OWASP browser guidance](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html) informs the write guard. It rejects non-same-origin browser metadata, compares an Origin or Referer when provided, and preserves headerless machine clients. This is not a token-based browser guarantee: older or privacy-constrained browsers can omit those headers. Do not rely on Basic credentials for an externally exposed browser application; use a reviewed identity/session design and a dedicated CSRF control first.
- Generate distinct strong API and metrics credentials via the deployment secret manager. Set least-privilege Oracle runtime grants separate from schema migration grants where available; verify backup/restore and database transport in the target environment.
- For Level 2 follow-up, review ASVS V16 logging and error handling: structured application events hide bodies, authorization headers and raw URLs; verify collector permissions, retention, review/alerts and handling of sensitive fields across proxies/frameworks.

## Repeat the project checks

Run `./mvnw -B -ntp verify` with Java 25 and Docker. `BrowserWriteGuardShould` covers policy classification, `SecurityControlsIT` covers the default authenticated application/probe/docs behavior and a same-origin API write, and `ContractFreezeIT` exercises explicitly enabled OpenAPI docs. These tests run against the project test environment, not the public edge or a production database.
