# ROOTED backend deployment workflow

## Current state

The backend is a Spring Boot 4 / Java 21 service using PostgreSQL (Neon). The
existing public service is hosted at `https://rooted-backend-m9hc.onrender.com`.
The latest local and GitHub baseline is commit `d65ec85`. Previous deployment
checks confirmed the new token-protected music API and Neon health behavior, but
the Render health endpoint showed its cold-start page during this audit. The
Render dashboard was not available to confirm its currently deployed commit,
branch, environment values, or database resource. Do not re-point the existing
service to a new branch until that deployed commit is confirmed.

The local `testing` branch has been created from `d65ec85`. Keep the existing
Render service and its production data unchanged until the Render settings are
reviewed and a dedicated staging service is ready. Never point testing to the
production Neon connection string.

## Two independent backend services

Create a second Render Web Service from the same
`Rajarathinamgunasekaran93844/rooted-backend` repository:

| Setting | Testing service | Existing production service |
| --- | --- | --- |
| Branch | `testing` | Confirm current live branch before changing it to `production` |
| Runtime | Docker | Keep current runtime/build settings |
| Database | Dedicated Neon test branch/database | Existing production Neon database |
| Proxy token | New testing-only `ROOTED_API_PROXY_TOKEN` | Existing production token, unchanged |
| Razorpay | Test-mode credentials and webhook secret | Production credentials only when the business is ready for live payments |
| CORS | Testing site origin and local development | `https://www.soundsrooted.com` only if direct browser API access is used |

Provision the dedicated Neon test branch/database first. It must not share the
production connection string, password, storage, or payment configuration. Use a
separate Render project/environment when available so production secrets are
not linked to the testing service.

Configure the testing service with:

- `NEON_DATABASE_URL` (or `DATABASE_URL`) for the dedicated test database
- `ROOTED_API_PROXY_TOKEN` (a newly generated test-only value)
- `CORS_ALLOWED_ORIGINS=https://rooted-frontend-iota.vercel.app,http://localhost:5173`
- Razorpay Test Mode `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and
  `RAZORPAY_WEBHOOK_SECRET`
- The required music price variables, if they differ from the code defaults

Set the testing Vercel Preview variables `ROOTED_BACKEND_URL` and
`ROOTED_API_PROXY_TOKEN` to this testing service and its matching token. Do not
copy or reuse the production token.

For production, preserve the current service URL and all current settings during
this setup. Before setting that service to the `production` branch, verify the
deployed commit in Render. Its database and proxy token must remain production-
only. Set the matching production Vercel variables only in Vercel's Production
environment.

## Database and payment safeguards

- Every environment uses its own Neon branch/database, user/password, and
  backup/restore points. The JPA `ddl-auto=update` migration applies only to the
  database configured for that service.
- Run integration tests only against a disposable Neon test database using
  `NEON_TEST_DATABASE_URL` and optional `NEON_TEST_DATABASE_PASSWORD`.
- Use test Razorpay credentials and a webhook URL under the testing site for
  client demos. Never use production keys or trigger a live transaction while
  testing.
- Keep all database, proxy, Razorpay, and webhook secrets on the backend host or
  in local ignored `.env` files. No secret belongs in `VITE_*` variables or Git.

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
