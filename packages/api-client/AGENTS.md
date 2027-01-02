# @marunthagam/api-client — AGENTS.md

Owner: Nitheesh. `src/generated/` is produced from `contracts/openapi/marunthagam-api.yaml` by `pnpm gen:api` — **never edit by hand**; resolve conflicts by regenerating. `src/client.ts` is a thin wrapper: base URL, credentials/cookies (web and desktop) or `getRefreshToken` (phone app only: the refresh token goes in the body to `/api/v1/auth/app`, no cookies), `X-Branch-Id`, `Idempotency-Key`, Problem Details → typed `ApiError`. `src/problem.ts` holds the words people read for an `ApiError`, for the web and the phone app.
