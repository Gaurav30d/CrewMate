# Architecture

```mermaid
flowchart LR
    WEB[React web app :5173] -->|JWT| GW[api-gateway :8090]
    GW --> AUTH[auth-service]
    GW --> UB[user-brand-service]
    GW --> CON[content-service]
    GW --> AI[ai-generation-service]
    GW --> NOT[notification-service]
    GW --> SOC[social-integration-service]
    AI -->|user JWT| UB & CON & SOC
    AI -.->|internal secret| UB
    AI --> GEM[Gemini]
    SOC --> YT[Google OAuth / YouTube]
    SOC --> R[(Redis)]
    CON -->|outbox| K[[Kafka]]
    K --> NOT
    NOT -.->|internal secret| AUTH
    NOT --> SMTP
    AUTH & UB & CON & NOT & SOC --> DB[(MySQL, one schema each)]
```

No service reads another service's schema. They cooperate through HTTP or Kafka.

## Web app

`frontend/` is a single-page app that talks only to the gateway. React Query owns server data; nothing is duplicated in a client store.

- **Session:** the token lives in `sessionStorage` for the tab. When its 15 minutes are up, the page stays as it is and asks for the password.
- **Drafts and AI results** are kept in `localStorage` per user, because generation results are not stored by the backend. Signing out removes them.
- **YouTube:** the app asks for the authorization address with its JWT, checks that it points to Google, and navigates there. Google calls the backend, which redirects to a configured page with only `connected`, `denied` or `failed`.

## API gateway

Built on Spring Cloud Gateway Server WebMVC (Spring Cloud 2026.0.0, which targets Spring Boot 4.2.0). WebMVC matches the servlet stack used by every other module.

| Path | Service |
|---|---|
| `/api/auth/**` | auth |
| `/api/profiles/**`, `/api/brand-brain/**` | user-brand |
| `/api/ideas/**`, `/api/library/**`, `/api/calendar/**`, `/api/tasks/**` | content |
| `/api/generations/**` | ai-generation |
| `/api/notifications/**` (GET, PATCH, DELETE) | notification |
| `/api/integrations/**` | social |

- **Public paths:** `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/integrations/youtube/oauth/callback`, `GET /actuator/health/**`. Everything else needs a valid JWT.
- **Internal paths:** `/api/internal/**` is denied and has no route.
- **Header hygiene:** `X-Internal-*`, `X-Delegated-*` and `X-User-*` headers from clients are removed.
- **Defence in depth:** the original JWT is forwarded and each service validates it again, so bypassing the gateway gains nothing.
- **Failures:** a service that cannot be reached gives 503, a timeout 504, another transport failure 502. Responses from services pass through unchanged.
- **Routing is static.** Addresses come from environment variables. With a fixed set of services, a discovery server would add a component without solving a current problem.
- **One read timeout** (120 s) applies to all routes because generation can be slow.

## Security

- HS256 JWTs issued by auth-service. Services take the user ID from the token subject only, never from a request parameter.
- Data access is scoped by user ID. Another user's resource returns 404, so its existence is not revealed.
- Service-to-service endpoints use a separate filter chain and a shared secret in `X-Internal-Secret`. A user JWT is not accepted there.
- Passwords are hashed with BCrypt.
- YouTube tokens are encrypted with AES-256-GCM before being stored. The OAuth flow uses PKCE and single-use state. The page the callback redirects to comes from configuration, never from the request, so it cannot be used as an open redirect.

## Redis cache for YouTube analytics

Only channel, video list and video detail analytics responses are cached.

```
crewmate:social:youtube-analytics:v1:{userId}:{accountId}:{account.updatedAt}:{operation}:{sha256(parameters)}
```

1. The account is loaded from MySQL and its ownership, status and scopes are checked **before** the cache is read. A cached entry can never bypass authorization.
2. A miss calls Google and stores the response for 15 minutes. Errors are not cached.
3. The account's `updatedAt` is in the key, so a reconnect, refresh or re-authorization stops old entries being used immediately. They then expire by TTL.
4. If Redis is down, requests go to Google. The client rejects commands while disconnected instead of queueing them, and keeps reconnecting every few seconds. Redis health does not affect service health.
5. OAuth tokens never enter Redis: only response DTOs are serialized.

Trade-off: during a Redis outage every request uses YouTube quota.

## AI generation

- Spring AI 2.1.0 with the Google GenAI client. Model output is requested as structured data, then validated in code.
- Idea generation combines the profile, reviewed Brand Brain attributes, recent ideas and, optionally, live YouTube videos. With no context and no instructions it returns 400 with guidance.
- Ideas are suggestions: nothing is saved until the client posts one to `/api/ideas`.
- Validation is all-or-nothing. A wrong count, duplicate or unknown Brand Brain reference gives 502.
- The Google SDK never times out by default and retries five times on its own. `GeminiClientConfig` limits a generation to 45 seconds in total and two attempts.

## Reminders and email

Tasks reach the notification service through a transactional outbox and Kafka. See [EVENT_ARCHITECTURE.md](EVENT_ARCHITECTURE.md).

## Observability

Each service exposes only `/actuator/health`, without component details, plus liveness and readiness. SMTP and Redis are excluded from health because their outages are tolerated.
