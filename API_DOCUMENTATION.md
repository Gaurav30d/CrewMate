# API documentation

Base URL: `http://localhost:8090` (the gateway).

Send `Authorization: Bearer <accessToken>` on every request except those marked **public**. IDs are UUIDs and timestamps are ISO-8601 UTC.

## Conventions

Every error has this shape. Validation problems are described in `message`.

```json
{ "timestamp": "2026-12-22T08:41:00Z", "status": 404, "error": "Not Found", "message": "…", "path": "/api/ideas/…" }
```

| Status | Meaning |
|---|---|
| 400 | Invalid input |
| 401 | Missing, invalid or expired token |
| 403 | Not allowed. With a valid token, every `/api/internal/**` path gives this |
| 404 | Not found, or owned by another user |
| 409 | Conflict with existing data |
| 502 | Gemini, Google or another upstream failed or returned unusable output |
| 503 / 504 | A service is unavailable / too slow |

Lists accept `page` (default 0) and `size` (default 20, at most 100) unless noted. Request bodies list fields; `*` marks a required one.

## Auth

| Method and path | Body | Success |
|---|---|---|
| `POST /api/auth/register` **public** | `name*`, `email*`, `password*` (at least 8 characters) | 201 |
| `POST /api/auth/login` **public** | `email*`, `password*` | 200: `accessToken`, `tokenType`, `expiresIn`, `user` |
| `GET /api/auth/me` | | 200 |

## Creator profile

| Method and path | Body | Success |
|---|---|---|
| `PUT /api/profiles/me` | `niche*`, `language*`, `targetAudience*`, `contentPillars*` (1 to 10), `brandVoice*`, `bio`, `brandPreferences` | 201 when created, 200 when updated |
| `GET /api/profiles/me` | | 200, or 404 if none is saved |

## Brand Brain

| Method and path | Body | Notes |
|---|---|---|
| `GET /api/brand-brain` | | All attributes with review status |
| `GET /api/brand-brain/context` | | Profile plus the attributes used for generation |
| `PATCH /api/brand-brain/items/{itemId}` | `action*` (`ACCEPT`, `REJECT`, `EDIT`), `label`, `description`, `hypothesis` | |
| `POST /api/brand-brain/items` | `attributeType*`, `label*`, `description`, `hypothesis` | 201 |

`attributeType`: `PILLAR`, `RECURRING_THEME`, `CONTENT_FORMAT`, `TONE_STYLE`, `AUDIENCE_HYPOTHESIS`, `COVERED_TOPIC`, `CONTENT_GAP`.

## AI generation

All are `POST` and return 200. Results are not saved, except for the Brand Brain analysis.

| Path | Body |
|---|---|
| `/api/generations/ideas` | `ideaCount` (1 to 10, default 5), `language`, `instructions` (max 500), `preferredFormat`, `accountId`, `includeUnlisted` (needs `accountId`) |
| `/api/generations/hooks` | `idea*`, `niche*`, `targetAudience`, `brandVoice`, `language`, `hookCount` |
| `/api/generations/scripts` | `idea*`, `hook*`, `niche*`, `targetAudience`, `brandVoice`, `language`, `platform`, `durationSeconds` |
| `/api/generations/repurpose` | Either `libraryItemId`, or `sourceType` and `sourceContent` with optional `sourceTitle`; `targetPlatforms*`, `niche`, `targetAudience`, `brandVoice`, `language`, `additionalInstructions` |
| `/api/generations/performance-coach` | `accountId*`, `month` (`2026-11`) |
| `/api/generations/brand-brain/analyze` | `accountId*`, `maxVideos` (1 to 20, default 20), `includeUnlisted`, `forceRefresh` |

Idea generation returns exactly `ideaCount` ideas, a `contextSummary` and `limitations`. With no saved context and no `instructions` it returns 400. To keep an idea, post it to `/api/ideas`.

`targetPlatforms`: `INSTAGRAM_REEL`, `YOUTUBE_SHORT`, `LINKEDIN_POST`, `INSTAGRAM_CAPTION`. These produce text only; CrewMate does not publish.

## Ideas

| Method and path | Body or filters |
|---|---|
| `POST /api/ideas` (201) | `title*`, `description`, `category`, `status` |
| `GET /api/ideas` | `status`, `page`, `size` |
| `GET`, `PUT`, `DELETE /api/ideas/{id}` | same body for `PUT`; `DELETE` returns 204 |

`status`: `IDEA`, `PLANNED`, `IN_PROGRESS`, `COMPLETED`.

## Content library

| Method and path | Body or filters |
|---|---|
| `POST /api/library` (201) | `title*`, `contentType*` (`HOOK`, `SCRIPT`, `REPURPOSED`), `content*` |
| `GET /api/library` | `contentType`, `page`, `size` |
| `GET`, `PUT`, `DELETE /api/library/{id}` | `PUT`: `title`, `content`, at least one |
| `POST /api/library/repurposed` (201) | `platform*`, `title*`, `hook*`, `callToAction*`, `sections`, `body`, `caption`, `hashtags`, `estimatedDurationSeconds`, `sourceLibraryItemId`, `sourceType`. Video platforms need `sections` and `estimatedDurationSeconds`; written ones need `body` |
| `POST /api/library/repurposed/batch` (201) | `drafts*`: 1 to 10 of the above, saved in one transaction |
| `GET /api/library/repurposed` | `platform`, `sourceLibraryItemId`, `page`, `size` |
| `GET`, `PUT`, `DELETE /api/library/repurposed/{id}` | `PUT`: the same fields without `platform` and the source fields |

## Calendar

| Method and path | Body or filters |
|---|---|
| `POST /api/calendar` (201) | `title*`, `scheduledAt*`, `platform`, `status`, `ideaId`, `libraryItemId`, `notes` |
| `GET /api/calendar` | `status`, `from`, `to`, `page`, `size` |
| `GET`, `PUT`, `DELETE /api/calendar/{id}` | |
| `PATCH /api/calendar/{id}/status` | `status`: `PLANNED`, `READY`, `PUBLISHED`, `CANCELLED` |

## Tasks

| Method and path | Body or filters |
|---|---|
| `POST /api/tasks` (201) | `title*`, `taskType*`, `priority*`, `description`, `status`, `calendarEntryId`, `dueAt`, `reminderAt` (not after `dueAt`) |
| `GET /api/tasks` | `status`, `priority`, `taskType`, `page`, `size` |
| `GET /api/tasks/upcoming`, `GET /api/tasks/overdue` | `page`, `size` |
| `GET`, `PUT`, `DELETE /api/tasks/{id}` | |
| `PATCH /api/tasks/{id}/status` | `status`: `TODO`, `IN_PROGRESS`, `COMPLETED` |

`taskType`: `RECORD`, `EDIT`, `SCRIPT`, `THUMBNAIL`, `CAPTION`, `PUBLISH`, `OTHER`. `priority`: `LOW`, `MEDIUM`, `HIGH`.

## Notifications

| Method and path | Notes |
|---|---|
| `GET /api/notifications`, `GET /api/notifications/unread` | `page`, `size` |
| `GET /api/notifications/unread/count` | |
| `PATCH /api/notifications/{id}/read`, `PATCH /api/notifications/read-all` | |
| `DELETE /api/notifications/{id}` | 204 |

`POST /api/notifications` exists in the service for manual testing. The gateway does not route it.

## YouTube integration

| Method and path | Notes |
|---|---|
| `POST /api/integrations/youtube/oauth/authorization-url` | 200 with `{ "authorizationUrl": "…" }`. For browser clients |
| `GET /api/integrations/youtube/oauth/authorize` | 302 to Google. For clients that can send the bearer header |
| `GET /api/integrations/youtube/oauth/callback` **public** | Called by Google. Protected by single-use state and PKCE. See below for the response |
| `GET /api/integrations/accounts` | Optional `platform=YOUTUBE` |
| `GET /api/integrations/accounts/{accountId}` | Never includes tokens |
| `POST /api/integrations/accounts/{accountId}/refresh` | Refreshes channel details and invalidates cached analytics |
| `GET /api/integrations/accounts/{accountId}/analytics/channel` | `startDate`, `endDate` |
| `GET /api/integrations/accounts/{accountId}/analytics/videos` | `startDate`, `endDate`, `pageToken`, `size` (1 to 10, default 10) |
| `GET /api/integrations/accounts/{accountId}/analytics/videos/{videoId}` | `startDate`, `endDate` |

Analytics may be up to 15 minutes old because of caching.

A browser cannot add the bearer header to a page navigation. The web app therefore calls `authorization-url` with its token, then navigates to the returned address.

The callback answers with a 302 to `OAUTH_RESULT_REDIRECT_URI` plus one query parameter, and never puts tokens, codes or error details in that address:

| Result | Meaning |
|---|---|
| `?youtube=connected` | The channel is connected |
| `?youtube=denied` | The user did not give access |
| `?youtube=failed` | Anything else, for example an expired state or a Google account without a channel |

If `OAUTH_RESULT_REDIRECT_URI` is blank, the callback returns JSON instead.

## Internal endpoints

Called between services with `X-Internal-Secret`; not reachable through the gateway.

| Method and path | Caller |
|---|---|
| `GET /api/internal/users/{userId}/email` (auth) | notification-service |
| `PUT /api/internal/brand-brain/users/{userId}/snapshot` (user-brand) | ai-generation-service |
