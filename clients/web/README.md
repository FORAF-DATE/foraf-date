# FORAF-DATE Web client

React 19 + TypeScript + Vite single-page app for patients. The same bundle is wrapped by Capacitor for the Android client (`clients/android`).

## Scripts

Run them from `clients/web`:

| Script | What it does |
| --- | --- |
| `npm run dev` | Vite dev server with the API proxy |
| `npm run typecheck` | `tsc --noEmit` |
| `npm test` | Vitest unit tests (`tests/`) |
| `npm run build` | Type check and production build into `dist/` |

End-to-end tests live in the root `tests/e2e` and run through Docker Compose (see the root README).

## Source layout (`src/`)

| Folder | Content |
| --- | --- |
| `main.tsx` | Application entry |
| `app/` | `App`, the root component |
| `routes/` | `AppRouter`, the route table; each dashboard section is its own URL (`/bienvenida`, `/bienvenida/mis-datos`, `/bienvenida/reservar`, `/bienvenida/mis-citas`, `/bienvenida/mi-dinero`, `/bienvenida/mi-historial`, `/bienvenida/mis-ordenes`), the public `/verify-order/{code}` that the orders' QR opens, and the public `/verify/{code}` that the receipts' QR opens |
| `pages/` | One file per screen: `auth/SignInPage`, `auth/RegisterPage`, `DashboardPage`, `profile/ProfilePage`, `booking/` (step by step booking), `appointments/` (list, detail, payment and rescheduling), `money/` (movements, receipts and their public verification), `history/` (the patient's signed consultations, live, from MS-Medical-Records), `orders/` (exam and referral orders: PDF, result upload and removal, live, and their public verification, from MS-Clinical-Orders on port 8087; on an Android emulator the local file storage also needs `adb reverse tcp:4570 tcp:4570`), `NotFoundPage` |
| `components/ui/` | Visual pieces without effects or API calls (`Button`, `TextField`, `Modal`, `SignOutButton`, `ProfileForm`, ...) |
| `components/layout/` | What frames the pages: `AuthCard`, `Sidebar`, `SidebarLink` |
| `hooks/` | State and effects (`useCurrentPatient`, `useSignOut`, `useProfileForm`, `useNativeBackButton`, ...) |
| `services/` | `apiClient`, `authService`, `patientProfileService`, `bookingService` (with its live updates), `paymentService`, `recordService`, `liveNotices`, `receiptFile` and the session request helper |
| `utils/` | Pure helpers: validation, request building, API error classes and save-error interpretation |
| `types/`, `config/` | Shared types, the app URLs (`paths.ts`) and native API configuration |
| `index.css`, `styles/` | Stylesheet entry that imports one file per area (layout, dashboard, profile, responsive, forms, mobile) |

Messages shown to users are in Spanish; code and comments are in English.
