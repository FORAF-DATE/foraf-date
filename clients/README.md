# FORAF-DATE clients

| Folder | What it is | Stack | Talks to |
| --- | --- | --- | --- |
| [`web/`](web/README.md) | Patient app, also installable as a PWA | React, TypeScript, Vite | MS-Auth, MS-Patients, MS-Service-Catalog, MS-Appointments, MS-Payments |
| `android/` | Android app for patients: a Capacitor wrapper that ships the Web build (the QA APK loads it from the QA web address instead). It has no source layout of its own | Capacitor | The same services as `web/` |
| [`desktop/`](desktop/README.md) | Staff app for administration, reception and ophthalmologists | Electron, React, TypeScript, Vite | MS-Auth, MS-Service-Catalog, MS-MedicalProfessionals, MS-Appointments, MS-Payments |

Each client is an npm workspace of the repository root. Web and Desktop do not share code yet: each keeps its own copy.

## Source layout of `web/src` and `desktop/src`

| Folder | Holds | Must not |
| --- | --- | --- |
| `app/` | The root component | Hold screens or logic |
| `routes/` | The route table and, in Desktop, the guards by session and role | Draw screens |
| `pages/<module>/` | One screen per file, and beside it the sections that load or save its data. A screen with no module sits directly in `pages/` | Use raw `<button>`, `<input>` or `<select>`, or `useEffect` |
| `components/ui/` | Visual pieces that get everything through their own props | Declare state or effects, or import from `services/` |
| `components/layout/` | What frames the pages | Hold behavior without an interface (that is a hook) |
| `hooks/` | State and effects, one responsibility per hook | Contain JSX |
| `services/` | Communication with the API, and nothing else | Be imported by `components/` or `utils/` |
| `utils/` | Pure functions and error classes | Import React, `hooks/` or `services/` |
| `types/` | Shared types | |
| `config/` | Addresses and constants; the app URLs live only in `paths.ts` | |
| `styles/` | Stylesheets, all imported by `index.css`; `colors.css` holds the palette | Write a color outside `colors.css` |

### Where a new file goes

1. It draws something and only needs props: `components/ui/`.
2. It frames several pages: `components/layout/`.
3. It is a screen, or a part of one that loads or saves data: `pages/<module>/`.
4. It keeps state or runs effects: `hooks/`.
5. It calls a microservice: `services/`.
6. It is a rule or a transformation with no React: `utils/`.

ESLint checks these rules (`eslint.config.mjs` in the repository root; `npm run lint` there runs both clients, and so does CI).

Imports only go downwards: nothing outside `pages/` and `routes/` imports from `pages/`.

Messages shown to users are in Spanish; code and comments are in English.

## Desktop process folders

| Folder | Holds |
| --- | --- |
| `desktop/electron/` | The main process and the preload script. The renderer reaches the services through it, so the session cookie never reaches the page |
| `desktop/shared/` | The contract of the preload bridge, imported by both processes |

## Commands

Install once from the repository root with `npm ci`. Then, with `--workspace foraf-date-web` or `--workspace foraf-date-desktop`:

| Command | What it does |
| --- | --- |
| `npm run dev` | Vite development server |
| `npm run typecheck` | Type check |
| `npm run lint` | ESLint, including the folder rules above |
| `npm test` | Unit tests (`tests/` of each client) |
| `npm run build` | Production build |

Desktop also has `npm start` (build and open the app) and `npm run build:installer` (Windows installer). The Android commands are in the [root README](../README.md#mobile-clients).

End-to-end tests of Web and Desktop live in [`tests/e2e`](../tests/e2e/README.md) and run through Docker Compose.
