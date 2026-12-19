# Friends deploy — run 50471253486 (2026-12-19T09:33Z)

- Account ID looks right (32 hex characters).
- API token length: 53 characters (a Cloudflare API token is normally about 40-55).
- Account-token check: HTTP 200 []
- User-token check: HTTP 401 ["Invalid API Token"]
- Token accepted (status: active).
- workers.dev subdomain: mugiverse
- Server tests and typecheck passed.
- Signing certificate fingerprint read for com.fenrirread.app.
- Pages project already existed (reused).
- Pages site: https://mugiverse-friends.pages.dev
- Pages site published (rules pages + /.well-known/assetlinks.json).
- Turnstile widget already existed (hostnames refreshed).
- Turnstile site key (public): 0x4AAAAAAG1I7sx5gEWFh3De — hostnames mugiverse-community-test.mugiverse.workers.dev, mugiverse-friends.pages.dev
- Worker deployed: https://mugiverse-community-test.mugiverse.workers.dev
- RECOVERY_PEPPER kept.
- AUDIT_KEYS kept.
- AUDIT_KEY_ID kept.
- OWNER_CLAIM_HASH set.
- TURNSTILE_SECRET set (real widget secret).
- Worker answered HTTP 401 on a party endpoint without sign-in (401/403/404/426 = alive and refusing as expected; 000 = not reachable yet).
- Pages /terms answered HTTP 200.

MUGI_FRIENDS_SERVER_URL=https://mugiverse-community-test.mugiverse.workers.dev
