# Pantrio mobile identity

Keycloak is an opt-in alternative; the Render pilot continues to use [Supabase Auth](supabase-mobile-pilot.md). Activate only one of `production-oidc` and `production-supabase-auth`. If both are active, startup fails before creating a decoder or serving traffic.

The `production-oidc` Spring profile enables a narrow mobile API. Only authenticated `GET /api/v2/products/{barcode}` is enabled, with scope `pantrio.product.read`. A token must also have the configured issuer and audience and carry a subject and expiry. Storage, stock and other business APIs remain closed, including to Basic authentication. Health and authenticated Prometheus remain handled by the operational chain. Keep management access private. The default profile still runs the legacy Basic inventory API for trusted local use; **do not publish the default profile to the internet**.

Set these via deployment configuration; there are no production OIDC defaults:

| Environment variable | Purpose |
| --- | --- |
| `SPRING_PROFILES_ACTIVE=production-oidc` | Select the restricted production API. |
| `PANTRIO_MOBILE_OIDC_ISSUER` | Exact public HTTPS Keycloak realm issuer. |
| `PANTRIO_MOBILE_OIDC_JWK_SET_URI` | HTTPS Keycloak JWKS URI on the same origin; the application does not follow redirects. |
| `PANTRIO_MOBILE_OIDC_AUDIENCE` | Intended API audience, for example `pantrio-api`. |

For Keycloak, create a public OIDC Android client using Authorization Code with required PKCE S256 and exact redirect registration. Disable password grants and implicit flow; set no client secret on the device. Configure an optional client scope named `pantrio.product.read`, include it in the access token's scope, and attach a hardcoded audience mapper on that scope to add the API audience to **access tokens only**. Request `openid pantrio.product.read` in the Android application. Select an asymmetric RS256 realm signing key (Spring's decoder default); rotate via JWKS. Do not send ID tokens to the API. Verify token issuance, scope assignment, HTTPS, key rotation and the actual production ingress before rollout.

The separate `feature/mobile-identity` branch is a local integration experiment, not a production reference deployment. This change provisions nothing and does not change Supabase or Oracle.

## Before opening household inventory

1. Link the validated OIDC issuer and subject to an opaque, server-assigned account ID. Do not use email, username or client-supplied identity as an account key. Support separate sign-ins for each person.
2. Persist household membership and role server-side. Scope all reads and writes by membership and object: shared storage belongs to its household; private storage belongs to its account. Treat an absent or revoked membership as denied. Use workspace/owner-scoped queries and database constraints, not just endpoint roles.
3. Add a dedicated verified-account bootstrap response for mobile and explicit account-bound synchronization. Use server-side idempotency per account/workspace and never import demo inventory automatically.
4. Verify positive and negative cross-account/household cases with two ordinary users and an ordinary revoked membership before enabling inventory endpoints.

Routing tests use Spring MVC and a controlled decoder; claim checks are separate. They do not prove live Keycloak issuance or production access policy.
