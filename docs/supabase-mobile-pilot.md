# Supabase Auth mobile pilot

Use a dedicated Supabase project and operator-provisioned email/password accounts for a closed pilot. The backend does not create, confirm, invite or reset accounts. Configure account enrollment and anonymous sign-ins as disabled, use provider rate limits and normal credential recovery, and review the [Supabase production checklist](https://supabase.com/docs/guides/deployment/going-into-prod). The Android app must use Supabase's publishable key only, never the secret or service-role key. Send the Supabase session access token to Pantrio as `Authorization: Bearer …`; never log it.

## Backend settings

| Variable | Required setting |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `production-supabase-auth`. |
| `PANTRIO_MOBILE_SUPABASE_ISSUER` | Exact project HTTPS issuer, ending in `/auth/v1`. |
| `PANTRIO_MOBILE_SUPABASE_JWK_SET_URI` | Issuer plus `/.well-known/jwks.json`; same origin, no redirects. |
| `PANTRIO_MOBILE_SUPABASE_ALLOWED_SUBJECTS` | Comma-separated canonical Supabase user UUIDs, managed by the operator. Empty or malformed values prevent startup. |

Use an asymmetrically signed Supabase project with RS256 or ES256 signing keys. The Pantrio profile verifies the key, exact issuer, `aud=authenticated`, required expiry, `role=authenticated`, explicitly false `is_anonymous`, and an exact server-side subject allowlist. Legacy shared-secret tokens are not accepted. The API does not use email, client-controlled metadata or a generic authenticated role to authorize a pilot account. An approved subject is required even if provider enrollment is separately restricted. Removing the user UUID from configuration and restarting removes pilot authorization independent of the access token's remaining life.

Only `GET /api/v2/products/{barcode}` is available. The profile does not expose household, inventory, stock, account or synchronization APIs. HTTP Basic cannot reach the business API under this profile. Probe and authenticated metrics endpoints retain their separate policy. No credentials, project IDs or pilot subject IDs are set in source. Omit the profile only for trusted local development; the default profile still exposes the legacy Basic inventory API.

References: [Supabase JWT verification](https://supabase.com/docs/guides/auth/jwts), [JWT fields](https://supabase.com/docs/guides/auth/jwt-fields), [password authentication](https://supabase.com/docs/guides/auth/passwords) and [signing keys](https://supabase.com/docs/guides/auth/signing-keys). The repository tests run with ephemeral local test keys. They do not prove hosted key retrieval, provider policy or deployment correctness.
