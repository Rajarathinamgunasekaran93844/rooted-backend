# ROOTED backend

Spring Boot API for the ROOTED site. It stores community subscriptions and newsletter signups separately, along with music purchase history, verified payment records, and download records, and exposes the current public catalog content.

## Run locally

```powershell
mvn spring-boot:run
```

The backend requires a reachable Neon PostgreSQL database and runs at `http://localhost:8080`. It has no embedded database fallback; startup fails when the database URL or credentials are missing or the database cannot be reached.

On Windows, if Java reports a `PKIX path building failed` error when connecting to Razorpay, run it with Windows' trusted root certificates. This keeps normal certificate validation enabled:

```powershell
$env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Djavax.net.ssl.trustStoreType=Windows-ROOT".Trim()
.\mvnw.cmd spring-boot:run
```

Use the platform's default Java trust store on hosted Linux deployments; this Windows setting is for local development only.

### Connect a local run to Neon

Copy `.env.example` to `.env.testing` in this backend directory, then set `NEON_DATABASE_URL` to a dedicated testing Neon branch/database connection string. Keep it unquoted. The backend accepts both the standard `postgres://` or `postgresql://` URI and the Java `jdbc:postgresql://...?...` snippet. For a JDBC snippet, it reads `user` and `password` query parameters; if the password is masked or omitted, set it separately as `DATABASE_PASSWORD`. Spring Boot imports only `.env.testing`; it deliberately does not load a generic `.env`, which could contain production credentials. A standard Neon `DATABASE_URL` works too. A database URL and credentials are required for every run.

The Neon URL's query parameters are not passed through to pgJDBC: the application enforces TLS with certificate and hostname verification and requires SCRAM channel binding. This accepts Neon Console URLs that include `sslmode=require` and `channel_binding=require` while applying the stricter TLS verification setting. Use the host exactly as shown by Neon; a pooled hostname includes `-pooler`. Neon documents pooled and direct connection strings in its [connect from any app guide](https://neon.com/docs/connect/connect-from-any-app).

The previous PostgreSQL profile remains available for JDBC URLs without credentials. Set `SPRING_PROFILES_ACTIVE=postgres`, `DATABASE_URL=jdbc:postgresql://<Neon-host>:5432/<database>`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD`. Do not include an `sslmode` query parameter; the profile applies the same TLS and channel-binding settings.

The Docker image selects the PostgreSQL profile automatically. In Render, set `NEON_DATABASE_URL` to the full Neon connection string (or use the legacy JDBC variables) and set `ROOTED_API_PROXY_TOKEN`. The `/api/health` endpoint checks the configured database connection before returning `status: ok`.

The Vercel project also needs the server-only values `ROOTED_BACKEND_URL` (the HTTPS base URL of this service) and the same `ROOTED_API_PROXY_TOKEN`. Subscription and music purchase requests go through Vercel API functions, which limit request bodies and authenticate requests to this backend. The backend accepts direct loopback requests without a token only in local development; its health and public catalog endpoints remain available without the token. The signed Razorpay webhook endpoint is the only music API route that does not use this proxy token.

Configure Vercel Firewall rate-limit rules for `/api/subscriptions` and `/api/newsletter` (20 requests per minute each), `/api/music/orders` (10 per minute), and `/api/music/downloads` (10 per minute), keyed by source IP with a fixed 60-second window and the default `429` action. Publish the rules in the Vercel project dashboard; host-level firewall rules cannot be committed to `vercel.json`. Adjust the thresholds if normal traffic from a shared network needs more capacity.

Catalog GET responses are cached for five minutes; health and subscription responses are marked `no-store`. Duplicate subscription attempts receive the same generic success response as new subscriptions, so the endpoint does not reveal whether an email address is already stored.

## Integration tests

Integration tests require `NEON_TEST_DATABASE_URL` for a dedicated, disposable Neon branch. Set `NEON_TEST_DATABASE_PASSWORD` separately when the URL omits its password. Tests override the regular Neon settings and use `create-drop`, so do not point this test URL at a production database. Tests fail before connecting if the dedicated test URL is missing.

## Music purchases

Place full MP3s under `src/main/resources/private-music/`. Public `public/music/`
files in the frontend are short previews; full recordings are streamed only by
the authenticated download endpoint after the backend verifies a captured
payment. The backend creates the Razorpay order, validates the Checkout HMAC,
fetches the payment from Razorpay, processes signed webhooks, and stores
purchase, payment, and download rows in PostgreSQL.

Set these server-side environment values for Razorpay Test Mode:

| Variable | Purpose |
| --- | --- |
| `RAZORPAY_KEY_ID` | Test-mode Checkout key ID |
| `RAZORPAY_KEY_SECRET` | Test-mode server API key secret |
| `RAZORPAY_WEBHOOK_SECRET` | Secret configured for the webhook endpoint |
| `MUSIC_SOUND_PRICES_PAISE` | Optional comma-separated `soundNumber=paise` prices; defaults to `1=9900,2=14900,3=20000` |
| `MUSIC_TRACK_PRICES_PAISE` | Optional per-track overrides such as `yal-1=9900,yal-2=14900,yal-3=20000` |

On each backend host (and in local `.env.testing`), set that environment's Razorpay values
above and `ROOTED_API_PROXY_TOKEN`. Set `ROOTED_BACKEND_URL` and the same proxy
token in Vercel. The browser receives only the public key ID from the order
response; never put the API secret, webhook secret, or proxy token in frontend
variables.

In Razorpay Test Mode, configure the webhook URL as
`https://<your-site>/api/music/webhook`, subscribe to `payment.authorized`,
`payment.captured`, and `payment.failed`, and copy that webhook's secret into
`RAZORPAY_WEBHOOK_SECRET`. Enable automatic payment capture in Razorpay so
authorized payments reach `captured`; ROOTED only enables downloads after
capture is confirmed. Test with the Test Mode key pair first. When switching to
Live Mode, replace the API key ID, API key secret, and webhook secret with the
matching Live Mode values together.

The `newsletter_subscriptions` table is additive and is created by the same
`spring.jpa.hibernate.ddl-auto=update` setting; the existing `subscriptions`
table and its rows remain intact. The music tables (`music_customers`, `music_tracks`, `music_purchases`,
`music_payments`, `music_downloads`, and `razorpay_webhook_events`) are additive
and are created by the existing `spring.jpa.hibernate.ddl-auto=update` setting;
the existing `subscriptions` table and rows are not deleted. The private track
catalog is synchronized from the packaged MP3 files when the backend starts.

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
| POST | `/api/subscriptions` | Join the ROOTED community; stored in `subscriptions` |
| POST | `/api/newsletter` | Subscribe to newsletter updates; stored in `newsletter_subscriptions` |
| GET | `/api/music/tracks?instrumentSlug=yal&soundNumber=1` | Current active track price |
| POST | `/api/music/orders` | Save buyer/track and create a Razorpay order |
| POST | `/api/music/verify` | Verify Checkout signature and payment status |
| GET | `/api/music/status?purchaseId={id}` | Read order status using the purchase token |
| POST | `/api/music/cancel` | Record checkout cancellation |
| POST | `/api/music/failure` | Confirm a failed payment with Razorpay |
| POST | `/api/music/downloads` | Stream the purchased private track |
| POST | `/api/music/webhook` | Process signed, idempotent payment events |

Create a subscription with JSON such as:

```json
{
  "name": "Asha",
  "email": "asha@example.com",
  "interest": "archives"
}
```

`interest` is optional and accepts `documentary`, `instruments`, `archives`, `music`, or `all`. Each endpoint stores the name, normalized email, selected interest, status, and timestamps in its own table. An email can therefore join both lists once; a duplicate within either list returns the same generic success response as a new signup without writing another row. Invalid requests return `400 Bad Request` with field-level messages.
