# CrewMate

CrewMate is a workspace for content creators: profile and Brand Brain → ideas → hooks → scripts → repurposing → library → calendar → tasks and reminders → YouTube analytics → AI performance coach.

This repository holds a Java 21 / Spring Boot 4 multi-module backend and a React 19 / TypeScript web app in `frontend/`.

| Module | Port | Responsibility | Storage |
|---|---|---|---|
| `api-gateway` | 8090 | Single public entry point: routing, JWT check, CORS | none |
| `auth-service` | 8080 | Registration, login, JWT issuing | `crewmate_auth` |
| `user-brand-service` | 8081 | Creator profile, Brand Brain | `crewmate_user_brand` |
| `content-service` | 8082 | Ideas, library, calendar, tasks, reminder outbox | `crewmate_content` |
| `ai-generation-service` | 8083 | Gemini generation and analysis | none |
| `notification-service` | 8084 | Kafka consumer, in-app notifications, email | `crewmate_notification` |
| `social-integration-service` | 8085 | YouTube OAuth and analytics | `crewmate_social`, Redis cache |

More detail: [frontend/README.md](frontend/README.md), [ARCHITECTURE.md](ARCHITECTURE.md), [API_DOCUMENTATION.md](API_DOCUMENTATION.md), [EVENT_ARCHITECTURE.md](EVENT_ARCHITECTURE.md), [INTERVIEW_PREPARATION.md](INTERVIEW_PREPARATION.md).

## Run everything with Docker

Requires Docker Compose 2.23 or later and about 5 GB of memory for Docker.

1. Create your environment file and fill in the blank required values. The file says how to generate each one.

   ```bash
   cp .env.example .env
   ```

2. Build and start. The command returns once every service is healthy.

   ```bash
   docker compose up -d --build --wait
   ```

3. Check the gateway.

   ```bash
   curl http://localhost:8090/actuator/health
   ```

| Address | What |
|---|---|
| http://localhost:8090 | API gateway |
| http://localhost:8025 | Mailpit: reminder emails sent by the stack land here |
| localhost:3307 | MySQL (3307 avoids a MySQL already running on the host) |
| localhost:6379, localhost:9092 | Redis, Kafka |

The six services are not published to the host. MySQL, Redis and Mailpit are published on `127.0.0.1` only. The gateway and Kafka listen on all interfaces, and Kafka has no authentication, so avoid running this on an untrusted network.

Stop the stack and keep the data:

```bash
docker compose down
```

The MySQL user, password and grants are applied only when the data volume is first created. Changing `DB_PASSWORD` later does not change it in an existing volume.

To run only Kafka and start services from an IDE:

```bash
docker compose -f docker-compose.kafka.yml up -d
```

## Run the web app

Requires Node.js 22.12 or later, and the backend running at http://localhost:8090.

```bash
npm --prefix frontend install
```

```bash
npm --prefix frontend run dev
```

Open http://localhost:5173. The port is fixed because the gateway accepts browser requests only from `CORS_ALLOWED_ORIGINS`.

### Connect YouTube

Analytics, the Performance Coach and channel-based Brand Brain traits need a connected channel. Everything else works without one, and CrewMate starts normally when the Google variables are left blank; trying to connect YouTube returns `503` until they are set.

1. In Google Cloud, enable the YouTube Data API v3 and the YouTube Analytics API, and create an OAuth client of type "Web application".
2. Add `http://localhost:8090/api/integrations/youtube/oauth/callback` as an authorised redirect URI. It must equal `GOOGLE_REDIRECT_URI`.
3. While the consent screen is in testing, add your Google account as a test user.
4. Set the Google values in `.env`, restart the stack, then use **Settings > Connect YouTube**.

Google returns to the backend, which stores the connection and sends the browser to `OAUTH_RESULT_REDIRECT_URI`.

## Run services from an IDE

Set these variables in each run configuration. Never put real values in a committed file.

| Variable | Needed by |
|---|---|
| `JWT_SECRET` (same everywhere) | all, including the gateway |
| `DB_USERNAME`, `DB_PASSWORD` | auth, user-brand, content, notification, social |
| `INTERNAL_SERVICE_SECRET` (same everywhere) | auth, user-brand, ai-generation, notification |
| `GEMINI_API_KEY` | ai-generation |
| `SOCIAL_TOKEN_ENCRYPTION_KEY` | social |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` (optional; needed for YouTube OAuth) | social |

If `INTERNAL_SERVICE_SECRET` differs between services, reminder emails and saving a Brand Brain analysis fail while everything else appears to work.

### Useful settings

| Variable | Default | Effect |
|---|---|---|
| `GEMINI_MODEL` | `gemini-3.5-flash-lite` | Model used for all generation |
| `GEMINI_TIMEOUT` | `45s` | Total budget for one generation, including its retry |
| `GEMINI_MAX_ATTEMPTS` | `2` | Attempts on rate limits and server errors |
| `ANALYTICS_CACHE_ENABLED`, `ANALYTICS_CACHE_TTL` | `true`, `15m` | YouTube analytics cache |
| `CREWMATE_EMAIL_ENABLED` | `false` (Compose: `true`) | Reminder emails |
| `EMAIL_MAX_AGE` | `24h` | Undelivered emails older than this are failed, not sent |
| `GATEWAY_CONNECT_TIMEOUT`, `GATEWAY_READ_TIMEOUT` | `2s`, `120s` | Gateway to service timeouts |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Browser origins allowed at the gateway |
| `OAUTH_RESULT_REDIRECT_URI` | `http://localhost:5173/app/settings` | Page the browser returns to after connecting YouTube. Blank returns JSON instead |
| `JPA_SHOW_SQL` | `false` | Print SQL |

## Tests

```bash
./mvnw clean test
```

Tests need no external services: they use H2, embedded Kafka and local HTTP stubs. They do not call Gemini or Google.

Frontend checks are listed in [frontend/README.md](frontend/README.md).

## Known limitations

- Schemas are managed by Hibernate `ddl-auto=update`. Introduce Flyway or Liquibase before production.
- Tests run on H2, so MySQL-specific behaviour such as `SKIP LOCKED` is not covered by the automated suite.
- Containers use one Kafka broker, no TLS and an unauthenticated Redis. This is a development setup.
- There is no rate limiting, refresh token or token revocation. Access tokens last 15 minutes; the web app then asks for the password again and keeps unsaved work.
- The YouTube OAuth state is tied to the CrewMate user, not to the browser that started the flow.
- There are no endpoints to change a name, email or password, delete an account, set notification preferences or disconnect a channel. The web app marks the account and notification ones as not available, and points to the Google Account page for removing channel access.
- A generation fails as a whole if any returned idea is invalid; partial results are not returned.
