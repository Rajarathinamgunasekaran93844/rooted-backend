# ROOTED backend deployment workflow

## Current state

The backend is a Spring Boot 4 / Java 21 service using PostgreSQL (Neon). The
existing Production service is `https://rooted-backend-m9hc.onrender.com`,
running branch `main` at commit `d65ec85` (`Add Neon-backed music purchase API`).
Its database, token, and service settings have not been changed.

A separate Render Web Service, `rooted-backend-testing`, runs branch `testing`
and uses the separate Neon project `rooted-testing`. Its URL is
`https://rooted-backend-testing.onrender.com`. The test proxy token was rotated
to match Vercel Preview branch `testing`. Pushing a validated commit to
`testing` triggers the Render test deployment. The test service's `/api/health`
returns `status: ok` and `database: connected`; the Vercel Preview proxy returns
the same result.

The repository refs checked on 2026-12-10 are `origin/main` at `d65ec85` and
`origin/testing` at `ea862ef`. The GitHub `production` branch was created from
`main` on 2026-12-10; GitHub reports it at the same revision as `main` (0 ahead,
0 behind). Render confirms the existing service currently deploys `main` at
`d65ec85`; its branch has not been changed to `production`. Do not change
Production deploy sources or merge testing changes until the client approves the
exact tested commit and separately authorizes the release.

## Two independent backend services

Create a second Render Web Service from the same
`Rajarathinamgunasekaran93844/rooted-backend` repository:

| Setting | Testing service | Existing production service |
| --- | --- | --- |
| Branch | `testing` | `main` (preserved) |
| Runtime | Docker | Keep current runtime/build settings |
| Database | Dedicated Neon test branch/database | Existing production Neon database |
| Proxy token | New testing-only `ROOTED_API_PROXY_TOKEN` | Existing production token, unchanged |
| Razorpay | Test-mode credentials and webhook secret | Production credentials only when the business is ready for live payments |
| CORS | Testing site origin and local development | `https://www.soundsrooted.com` only if direct browser API access is used |

The dedicated Neon project and testing database are provisioned. They do not
share the production connection string or password. Keep production secrets
unlinked from the testing service.

The testing service currently has these environment values configured:

- `NEON_DATABASE_URL` (or `DATABASE_URL`) for the dedicated test database
- `ROOTED_API_PROXY_TOKEN` (a newly generated test-only value)
- `CORS_ALLOWED_ORIGINS=https://rooted-frontend-iota.vercel.app,http://localhost:5173`
- Razorpay Test Mode `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and
  `RAZORPAY_WEBHOOK_SECRET` are not present in the Render testing service yet.
  Add test-mode credentials before demonstrating live checkout; never copy
  production values.
- The required music price variables, if they differ from the code defaults

Vercel Preview branch `testing` now has `ROOTED_BACKEND_URL` set to this testing
service and a test-only `ROOTED_API_PROXY_TOKEN` matching Render. Redeploy that
Preview when new testing code is pushed. Do not copy or reuse the production
token.

For production, preserve the current service URL and all current settings. The
service remains on branch `main`; neither Render Production settings nor
Production Vercel variables were changed. Keep it that way until the client
approves the exact testing commits and separately authorizes production release.

## Database and payment safeguards

- Every environment uses its own Neon branch/database, user/password, and
  backup/restore points. The JPA `ddl-auto=update` migration applies only to the
  database configured for that service.
- Run integration tests only against a disposable Neon test database using
  `NEON_TEST_DATABASE_URL` and optional `NEON_TEST_DATABASE_PASSWORD`.
- Use test Razorpay credentials and a webhook URL under the testing site for
  client demos. Never use production keys or trigger a live transaction while
  testing.
- Keep all database, proxy, Razorpay, and webhook secrets on the matching
  backend host or in local ignored `.env.testing` files. Never put production
  secrets in a local testing file. No secret belongs in `VITE_*` variables or Git.

## Checks and release process

- GitHub Actions runs the backend build and the database-independent
  `RazorpaySignatureTests` on pushes to `testing`/`production` and PRs targeting
  `production`.
- The database integration tests are intentionally not run by CI until a
  dedicated GitHub testing environment is configured with a disposable Neon
  branch. Never supply production database secrets to CI.
- Deploy testing changes to the testing Render service, verify its `/api/health`
  reports a connected test database, and exercise read/write flows only there.
- After explicit client acceptance of the corresponding frontend and backend
  testing commits, open reviewed PRs into `production`. Deploy only after both
  checks pass. Do not automatically merge or deploy testing changes.
- Before production release, verify a recent Neon restore point and record the
  deployed commit. Use Render's previous successful deploy rollback for backend
  code and Neon restore points for database recovery.

### Client approval and release record

The exact message `CLIENT APPROVED – PROCEED TO PRODUCTION` starts production
release preparation. It does not permit an immediate merge or deployment. First
verify the approved frontend and backend testing commit IDs, re-run the required
checks, review database compatibility, and prepare a rollback plan. Present the
release summary and wait for separate explicit authorization before executing
any production merge or deployment. Messages such as “looks good”, “done”, or
“continue” are not production authorization.

Record each release with these fields:

- Date and repository
- Branch and commit ID
- Modified files, features, and bug fixes
- Local build and test results
- Testing deployment status and URL
- Client approval status
- Production authorization and deployment status
- Remaining issues and rollback reference

## Commands

From `rooted-backend/rooted-backend`:

```powershell
git switch testing
./mvnw.cmd -B -Dtest=RazorpaySignatureTests verify
git add <reviewed-files>
git commit -m "Describe the tested change"
git push origin testing
```

To run the Neon integration suite locally, first set
`NEON_TEST_DATABASE_URL` to a dedicated disposable test database and follow the
existing backend README. Do not point that variable at production.
