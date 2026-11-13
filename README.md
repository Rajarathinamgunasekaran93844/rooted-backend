# ROOTED backend

Spring Boot API for the ROOTED site. It stores newsletter subscriptions and exposes the current public catalog content.

## Run locally

```powershell
mvn spring-boot:run
```

The default profile uses an embedded H2 database stored in `./data/rooted` and runs at `http://localhost:8080`.

To use PostgreSQL, set `SPRING_PROFILES_ACTIVE=postgres` and provide `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, and `ROOTED_API_PROXY_TOKEN`.
`DATABASE_URL` must be a JDBC PostgreSQL URL without an `sslmode` query parameter; the PostgreSQL profile enforces TLS with certificate and hostname verification. `ROOTED_API_PROXY_TOKEN` must be a long random value shared with the Vercel project; never put it in frontend source or a `VITE_` variable.
The Docker image selects the PostgreSQL profile automatically; configure those values in the container host before starting it.

For Neon, copy the connection details from the Neon Console's **Connect** dialog and store them only in the Render service environment. Set `DATABASE_URL` to `jdbc:postgresql://<Neon-host>/<database>` using the exact Neon host (including `-pooler` if you choose the pooled endpoint), then set the matching role and rotated password in `DATABASE_USERNAME` and `DATABASE_PASSWORD`. Do not add Neon query parameters such as `sslmode=require`; this profile enforces `sslmode=verify-full`, verifies certificates with Java's system trust store, and requires SCRAM channel binding. The health endpoint checks the configured database connection before returning `status: ok`.

The Vercel project also needs the server-only values `ROOTED_BACKEND_URL` (the HTTPS base URL of this service) and the same `ROOTED_API_PROXY_TOKEN`. Subscription requests go through a Vercel API function, which limits request bodies and authenticates requests to this backend. The backend accepts direct loopback requests without a token only in local development; its health and public catalog endpoints remain available without the token.

Configure a Vercel Firewall rate-limit rule for the exact path `/api/subscriptions`, keyed by source IP, with a fixed window of 60 seconds and a limit of 20 requests. Use the default `429` action and publish the rule. This host-level rule cannot be committed to `vercel.json`; it must be enabled in the Vercel project dashboard. Adjust the threshold if normal traffic from a shared network needs more capacity.

Catalog GET responses are cached for five minutes; health and subscription responses are marked `no-store`. Duplicate subscription attempts receive the same generic success response as new subscriptions, so the endpoint does not reveal whether an email address is already stored.

Database credentials belong in environment variables and must not be committed. The previous configuration included a database password in source; rotate that credential before deploying this version.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/health` | Service health check |
| GET | `/api/catalog/instruments` | Instrument catalog |
| GET | `/api/catalog/instruments/{slug}` | One instrument |
| GET | `/api/catalog/archives` | Archive collections |
| GET | `/api/catalog/research-areas` | Research topics |
| GET | `/api/catalog/videos` | Featured-film metadata |
| POST | `/api/subscriptions` | Create a newsletter subscription |

Create a subscription with JSON such as:

```json
{
  "name": "Asha",
  "email": "asha@example.com",
  "interest": "archives"
}
```

`interest` is optional and accepts `documentary`, `instruments`, `archives`, `music`, or `all`. Duplicate email addresses return `409 Conflict`; invalid requests return `400 Bad Request` with field-level messages.
