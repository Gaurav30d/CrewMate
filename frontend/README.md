# CrewMate web app

React 19, TypeScript, Vite, Tailwind CSS 4, React Router, React Query, Axios, Motion and Radix UI. Fonts are self-hosted.

## Run

The backend must be running; see the [main README](../README.md).

```bash
npm install
```

```bash
npm run dev
```

Open http://localhost:5173. The port is fixed because the gateway only accepts that origin by default.

| Variable | Default | Effect |
|---|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8090` | Address of the API gateway |

To change it, copy `.env.example` to `.env.local`. Every `VITE_` value is visible in the browser, so never put a secret there.

## Check

| Command | What |
|---|---|
| `npm run typecheck` | TypeScript |
| `npm run lint` | ESLint |
| `npm test` | Unit and component tests; no backend needed |
| `npm run build` | Type check and production build into `dist/` |

When hosting the build, serve `index.html` for unknown paths, and add the site's origin to `CORS_ALLOWED_ORIGINS` and its settings page to `OAUTH_RESULT_REDIRECT_URI`.

## Structure

| Folder | What |
|---|---|
| `src/app` | Routes and the error page |
| `src/layouts` | Sign-in and workspace shells |
| `src/features/*` | One folder per section. `api.ts` holds its types, limits and requests |
| `src/features/landing` | The scroll story. `chapters.ts` holds its text, positions and timing |
| `src/components` | Shared parts with no knowledge of a feature |
| `src/lib` | Session, drafts, AI generation, HTTP errors, dates |
| `src/styles` | Design tokens, type and global rules |

The design and its reasons are in [docs/frontend-design-spec.html](../docs/frontend-design-spec.html).

## Conventions

- **Dotted means still loose, solid means settled.** Planned content, open tasks and ideas are dotted; ready, published and completed are solid. A text label always goes with the mark.
- **Colours come from `styles/tokens.css`.** Tailwind's default palette is switched off. `terracotta` is for art, `action` for buttons and `link` for text, because only the last two have enough contrast.
- **Handwriting** appears on the landing page and in empty states only.
- **`PUT` replaces the whole record** in the backend, so forms always send every field.
- **Forms use `useDraft`**, so unsaved work survives a reload or an expired session.
- **AI requests go through `lib/generation.ts`**, which keeps them running when the page changes.
- **Never imply that CrewMate publishes.** People publish; the app records it with "Mark as published".

## Known limits

- Sessions last 15 minutes because the backend issues no refresh token.
- AI results that have not been saved exist only in this browser.
- Ideas and library items cannot be searched, because the backend has no search. Pickers offer the latest 100.
- Moving calendar entries by dragging needs a mouse. The date field in the entry does the same by keyboard or touch.
