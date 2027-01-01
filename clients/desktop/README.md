# FORAF-DATE Desktop client

Electron app for clinic staff (administrators, reception and ophthalmologists). The renderer is React 19 + TypeScript + Vite; the main process lives in `electron/`.

## Sections by role

| Role | Sections |
| --- | --- |
| Administrator | Inicio, Gestión de citas, Agenda del día, Caja, Reembolsos por autorizar, Servicios, Precio de los servicios, Reglas de citas, Especialistas, Personal |
| Receptionist | Inicio, Gestión de citas, Agenda del día, Caja, Servicios, Precio de los servicios |
| Ophthalmologist | Inicio, Mi agenda, Perfil |

From an appointment in «Mi agenda» the ophthalmologist opens «Historia clínica»: the patient's appointments, newest
first, and the record of each one (MS-Medical-Records, `VITE_RECORDS_API_BASE_URL`, local port 8086). The record is
written only while the appointment is in consultation; once signed it only takes added notes. The screen updates live.

In that screen the ophthalmologist also issues exam and referral orders while the appointment is in consultation,
and sees the patient's orders. «Órdenes por revisar» lists the results waiting: open the files, return them with a
reason or mark them reviewed (MS-Clinical-Orders, `VITE_ORDERS_API_BASE_URL`, local port 8087). Both update live.

## Scripts

Run them from `clients/desktop`:

| Script | What it does |
| --- | --- |
| `npm run dev` | Vite dev server for the renderer |
| `npm run typecheck` | Type checks the renderer and the Electron process |
| `npm test` | Vitest unit tests (`tests/`) |
| `npm run build` | Renderer build into `dist/` and Electron build into `dist-electron/` |
| `npm run start` | Build and open the app |
| `npm run build:installer` | Windows installer with electron-builder |

End-to-end tests live in the root `tests/e2e` and run through Docker Compose (see the root README).

## Renderer layout (`src/`)

| Folder | Content |
| --- | --- |
| `app/` | `App`, the root component |
| `routes/` | `AppRouter`, the route table; `RoleGuard`, which opens a section only to its roles; `StaffLayout`, which requires a session |
| `pages/<domain>/` | Screens and, next to them, their sections that load or save data (`BlocksSection`, `SpecialistFormSection`, ...) |
| `components/ui/` | Visual pieces without effects, state or API calls (`Button`, `TextField`, `ServiceTable`, `SpecialistForm`, ...) |
| `components/layout/` | What frames the pages: `AppShell`, `AuthFrame`, `AuthCard`, `RoleAccessPanel` |
| `hooks/` | State and effects, one per responsibility (`useCatalog`, `useServiceStatusChange`, `useStaffSignIn`, `useWeeklySchedule`, ...) |
| `services/` | Communication with the API: `apiClient`, one `*Service` per microservice and `liveUpdates` |
| `utils/`, `types/`, `config/` | Pure helpers and error classes, shared types, the routes (`paths.ts`) and the API base URLs (`api.ts`) |
| `index.css`, `styles/` | Stylesheet entry that imports one file per area |

## Shared contract (`shared/`)

`bridge.ts` describes what the preload script exposes to the renderer: the calls, their answers and the live stream messages. Both sides import it; the preload imports only its types because it runs sandboxed.

## Electron process (`electron/`)

| File | Responsibility |
| --- | --- |
| `main.ts` | Application lifecycle |
| `window.ts`, `menu.ts` | Main window and Spanish application menu |
| `apiBase.ts` | Base URL of each microservice (dev proxy or the address written by the build) |
| `ipc.ts` | IPC handlers; every one checks `isTrustedSender` and the API allow-list |
| `apiRoutes.ts` | Allow-list of the microservice routes the renderer may call |
| `streams.ts`, `streamReader.ts` | Live update streams (server-sent events) |
| `preload.ts` | The only bridge exposed to the renderer |

Messages shown to users are in Spanish; code and comments are in English.
