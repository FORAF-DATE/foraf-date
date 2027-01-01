# FORAF-DATE

Monorepo for the FORAF Foundation's ophthalmology appointment platform. It contains Java microservices, web, Android, and desktop clients, plus local Docker Compose and CI workflows.

## Quick Start

```powershell
# 1. Clone and configure
git clone https://github.com/FORAF-DATE/foraf-date.git
Set-Location foraf-date
Copy-Item .env.example .env
# .env.example lists names only: fill in the database, RabbitMQ and port values in .env
.\scripts\generate-jwt-keys.ps1 -UpdateEnv

# 2. Start all services (MS-Auth + Web)
docker compose up --build -d --wait

# 3. Open browser
Start-Process http://localhost:4173
```

## Start here

Use the repository-root `.env` for local configuration and set up the [JWT signing keys](#jwt-signing-keys-rs256) before starting Compose. Docker Compose loads `.env` automatically and Git ignores it. `.env.example` lists variable names only: after copying it to `.env`, fill in the values (Compose needs at least the database, RabbitMQ and port settings). Existing `.env` files keep working. Keep local test credentials out of `.env.example`; CI generates its own test values with `scripts/ci-env.sh`. GitHub Actions reads QA configuration from the GitHub `QA` environment's variables and secrets.

```powershell
# Start MS-Auth, PostgreSQL, and the web client
docker compose up --build -d --wait

# Optionally start MS-Patients, MS-MedicalProfessionals or MS-Service-Catalog
docker compose --profile patients up --build -d --wait
docker compose --profile medp --profile srvc up --build -d --wait

# Everything, including appointments (booking needs the four profiles)
docker compose --profile patients --profile medp --profile srvc --profile appt up --build -d --wait

# Run the optional MS-Auth k6 login test (configure AUTH_LOAD_* in .env); each k6 service is built from tests/load/Dockerfile
docker compose --profile load-test run --rm ms-auth-k6

# Optionally run MS-Patients profile load testing (configure PATIENTS_LOAD_* in .env)
docker compose --profile patients --profile load-test run --rm ms-patients-k6
```

**🔗 QA platforms:** the web, APK and installer addresses change every time QA is re-created. A full deployment writes them to the `QA_WEB_URL`, `QA_APK_URL` and `QA_DESKTOP_URL` variables of the GitHub `QA` environment.

## Documentation

- [Repository structure](#repository-structure)
- [Monorepo build (Turborepo)](#monorepo-build-turborepo)
- [Build client applications locally](#build-client-applications-locally)
- [MS-MedicalProfessionals](#ms-medicalprofessionals)
- [MS-Service-Catalog](#ms-service-catalog)
- [MS-Appointments](#ms-appointments)
- [MS-Payments](#ms-payments)
- [MS-Medical-Records](#ms-medical-records)
- [MS-Patients](#ms-patients)
- [React Web Client](#react-web-client)
- [Electron Desktop Client](#electron-desktop-client)
- [Root Maven build](#root-pomxml)
- [MS-Auth and load testing](#ms-auth-docker-compose-postgresql-flyway-and-health-check)
- [Terraform for the QA environment](terraform/environments/qa/README.md)

## Repository structure

```text
foraf-date/
├── .github/workflows/
│   ├── promotion.yml            # CI entry point for dev, QA and main
│   ├── ci.yml                   # Build, typecheck and unit tests
│   ├── backend-unit.yml
│   ├── backend-functional.yml
│   ├── backend-load.yml         # k6 suites
│   ├── frontend-e2e.yml
│   ├── desktop-e2e.yml
│   └── deploy-qa.yml
├── clients/
│   ├── android/       # Capacitor Android wrapper
│   ├── desktop/       # Electron + Vite + React staff portal
│   └── web/           # React + Vite + TypeScript PWA
├── integrations/n8n/  # Patient welcome-event workflow
├── scripts/
│   ├── mvn.cjs               # Cross-platform Maven Wrapper launcher for Turbo
│   ├── generate-jwt-keys.ps1 # Generate local RS256 keys for .env
│   ├── start-mobile.ps1      # Build or link an Android APK and generate its QR code
│   ├── start-n8n-local.ps1   # Run n8n locally
│   └── publish-qa-outlook-credential.ps1 # Send the Outlook credential to the QA environment
├── services/
│   ├── ms-auth/                  # Authentication and sessions
│   ├── ms-patients/              # Patient profiles
│   ├── ms-medical-professionals/ # Medical staff and availability
│   ├── ms-service-catalog/       # Ophthalmic services and standard price
│   ├── ms-appointments/          # Agenda and appointments
│   ├── ms-payments/              # Payments, refunds and receipts
│   └── ms-medical-records/       # Clinical record of each consultation
├── terraform/
│   ├── environments/qa/  # QA configuration, modules, and publication scripts
│   └── README.md         # Infrastructure and deployment guide
├── tests/
│   ├── e2e/           # Playwright tests of the Web and Desktop clients, with their Dockerfile
│   ├── load/          # One k6 folder per service, built into an image by load/Dockerfile
│   ├── smoke/         # Session cookie check run after a QA deployment
│   └── compose.ci.yml # Compose override used by the CI test runs
├── artifacts/         # Generated outputs (QR codes, load reports, backups); ignored by Git
├── docs/
│   ├── guias/         # Endpoint testing guides and test data
│   └── turborepo.md   # Monorepo pipeline, cache and troubleshooting
├── .env               # Local configuration; ignored by Git
├── .env.example       # Tracked example; not loaded by the QA workflow
├── compose.yml
├── package.json       # npm workspaces, root scripts and Turbo version
├── package-lock.json  # Single lockfile for the whole monorepo
├── pom.xml
├── turbo.json         # Shared task pipeline
└── README.md
```

Each directory under `services/` is a Maven project that can be built on its own within the checkout. See the [Terraform layout and deployment guide](terraform/environments/qa/README.md) for the QA architecture and communication paths.

## Monorepo build (Turborepo)

The repository is an npm workspaces monorepo orchestrated with
[Turborepo](https://turborepo.com/). Install once from the root; do not run
`npm install` inside `clients/*` or `services/*`.

```powershell
npm ci

npx turbo run build       # all clients and services
npx turbo run test:unit   # fast unit tests (Vitest + Java *UnitTest)
npx turbo run typecheck   # web and desktop TypeScript
npx turbo run test        # full suite; Java integration tests need Docker
npx turbo run clean       # remove dist/, release/, target/, ...
```

Turbo caches each package's outputs and logs in `.turbo/cache`. Repeating a
task without changes reports `>>> FULL TURBO`. Filter a package or its
dependents:

```powershell
npx turbo run build --filter=foraf-date-web
npx turbo run build --filter=@foraf-date/ms-patients...
npx turbo run cap:sync --filter=foraf-date-android
```

### What the Turborepo migration changed

| Area | Change |
|---|---|
| Root | Added `package.json` (workspaces `clients/*` + `services/*`, pinned `packageManager`, `allowScripts`) with the single `package-lock.json`, plus `turbo.json`. |
| Maven bridge | Added `scripts/mvn.cjs`, which selects `mvnw` or `mvnw.cmd` per platform. Each service gained npm scripts and a `turbo.json` that treats the root `pom.xml` as an input. |
| Clients | Added a `turbo.json` only for Android (`cap:sync`); web and desktop use the root pipeline and Turbo infers `VITE_*`. Added `test:unit` and `clean` scripts to each client. |
| Lockfiles | Removed `clients/*/package-lock.json`; the root lockfile is now the only one. |
| Cache hygiene | Added `.turbo/` to `.gitignore`/`.dockerignore` and declared task outputs (`dist/**`, `dist-electron/**`, `release/**`, `target/**`, Capacitor assets). |
| Docker | `clients/web/Dockerfile` now installs from the root workspaces instead of a per-client lockfile. |
| CI | `ci.yml` runs `npx turbo run lint typecheck test:unit build` with `.turbo/cache`; deploy and E2E workflows install from the root. |
| Compatibility | Electron is pinned to an exact `35.7.5` (electron-builder cannot resolve a hoisted range) and `capacitor.settings.gradle` points to the hoisted `../../node_modules`. |

Measured locally: `turbo run build` and `turbo run test:unit` reach
`>>> FULL TURBO` on repeat, editing one Java service only invalidates that
service, and the full CI pipeline (`lint typecheck test:unit build`) is
`10 cached, 10 total`. The task table, cache inputs/outputs, CI integration and
troubleshooting live in [docs/turborepo.md](docs/turborepo.md).

## Build client applications locally

Run these commands from the repository root. Dependencies are installed once
with `npm ci` (see [Monorepo build](#monorepo-build-turborepo)); re-run it only
when the root `package-lock.json` changes.

### Web

```powershell
npm run build --workspace foraf-date-web
```

The static site is generated in `clients\web\dist\`.

### Android standalone QA APK

This builds an APK with the web assets bundled locally; the QA pipeline instead builds it with `CAPACITOR_SERVER_URL` set to the QA web address. Clear `CAPACITOR_SERVER_URL` before syncing; if it is set, the APK will instead load the web app from that URL. JDK 21 and Android SDK 36 are required.

```powershell
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
Remove-Item Env:CAPACITOR_SERVER_URL -ErrorAction SilentlyContinue

Push-Location .\clients\android
try {
    npm run cap:sync
    if ($LASTEXITCODE -ne 0) { throw "Capacitor sync failed." }

    .\gradlew.bat assembleDebug
    if ($LASTEXITCODE -ne 0) { throw "Android debug build failed." }
} finally {
    Pop-Location
}
```

The debug APK is written to `clients\android\app\build\outputs\apk\debug\app-debug.apk`. It is for QA, not a signed release.

### Windows desktop installer

```powershell
npm run build:installer --workspace foraf-date-desktop
```

The x64 installer is generated in `clients\desktop\release\`. It is currently unsigned. These commands build files locally; they do not upload them or create AWS resources. 

## QA Platform Deployments

The QA workflow stores the web build in a private S3 artifact bucket and serves it from Nginx behind the internal ALB and HTTPS API Gateway. Open the web app with the `frontend_site_url` output; the private Nginx instance and artifact bucket are not direct public entry points. The public `foraf-date-qa` bucket is used only for Android and Windows downloads. After the backend is healthy, the workflow builds the native clients against the QA API and publishes their downloads. Set `frontend_upload_enabled = false` in the QA Terraform configuration to skip frontend publication and omit the Nginx instance. For manual publication with prebuilt files, use `.\terraform\environments\qa\scripts\publish-frontend.ps1`. See the [Terraform layout and deployment guide](terraform/environments/qa/README.md#frontend-and-downloads).

### Web Application (React PWA)
- **URL:** Read `frontend_site_url` from Terraform output after deployment.
- **Status:** HTTPS web client and same-origin API through API Gateway and the private ALB. Nginx serves the SPA; S3 stores its private build artifact.
- **Note:** The web client uses the API Gateway `/qa/` base path so browser cookies and API requests share one origin.
- **URL stability:** The default `execute-api` hostname contains an AWS-generated API ID. It stays the same while Terraform manages the same API resource in the remote QA state, but changes if that API is destroyed and recreated. To keep a public URL across full QA rebuilds, configure an API Gateway custom domain with an ACM certificate and DNS record when the application domain is available. Do not hard-code an `execute-api` ID as a Terraform input; AWS does not allow choosing that ID.

### Android Application (Capacitor)
- **APK Download:** [https://foraf-date-qa.s3.us-east-1.amazonaws.com/downloads/android/app.apk](https://foraf-date-qa.s3.us-east-1.amazonaws.com/downloads/android/app.apk)
- **Type:** Debug APK for QA testing. It loads the web app from the QA web address, so it does not open while QA is down
- **Installation:** Download and install on Android devices

### Desktop Application (Electron)
- **Installer Download:** [https://foraf-date-qa.s3.us-east-1.amazonaws.com/downloads/desktop/installer.exe](https://foraf-date-qa.s3.us-east-1.amazonaws.com/downloads/desktop/installer.exe)
- **Type:** Windows x64 installer (unsigned)
- **Filename:** FORAF-DATE-Desktop-Setup-1.0.0-x64.exe

**Important Notes:**
- The QA web client and API are served over HTTPS.
- The APK and desktop installer must exist before apply; the apply fails if either is missing
- Do not enter real credentials in the QA environment
- These are for visual QA testing only

## MS-MedicalProfessionals

MS-MedicalProfessionals (`services/ms-medical-professionals`, package `org.foraf.medp`) uses Java 21, Spring MVC, and PostgreSQL 16. Flyway creates `specialists`, `specialist_specialties` (specialty ids only), `weekly_schedules`, and `schedule_blocks` in the `ms_medp_db` database:

Its security validates MS-Auth RS256 JWTs locally and then asks MS-Auth at `MEDP_AUTH_BASE_URL` (`GET /api/auth/session`, remembered for `MEDP_AUTH_SESSION_CACHE_TTL`, 3 seconds by default) whether the session is still active: a signed-out token gets `401` on REST endpoints and on the live stream, and while MS-Auth cannot answer REST calls get `503`.

- `V1__init_schema.sql` defines the tables, foreign keys, unique `professional_license_number` and `auth_user_id`, and check constraints for statuses, block types, and time ordering.
- `V2__gist_exclusion.sql` enables `btree_gist` and adds `no_overlapping_active_blocks`, which rejects overlapping `ACTIVE` blocks for the same specialist. `RELEASED` blocks may overlap.
- MS-Service-Catalog owns the specialties. `V7__drop_local_specialties.sql` removes the local `specialties` table and its foreign key (earlier migrations still seed and translate it before it is dropped), so this service stores only the specialty ids. A specialist can only be registered with an active specialty of the catalog: the ids are validated with `CatalogValidationService.ListSpecialties` using the caller's token (`404` for an unknown or inactive id, `503` when the catalog cannot answer), and profile responses name the specialties from the same call, with `name: null` when the catalog is down.

Specialist profile access: `POST /api/v1/medical-professionals/specialists` and `PUT .../specialists/{specialistId}` accept `ADMIN` and `OPHTHALMOLOGIST`; `PATCH .../{specialistId}/status` stays `ADMIN`-only and `RECEPTIONIST` has no access. An ophthalmologist registers only their own profile: the owning account is the JWT subject, so `authUserId` can be omitted (or must equal their own account, otherwise `403`), and they can edit only the profile bound to that account (`403` for any other, `409` for a second profile or a license number already in use). An administrator must send `authUserId` (`400` without it) and can manage any profile. While an ophthalmologist's profile is `INACTIVE`, they get `403` when they update their profile (data, specialties or selected services), replace the weekly schedule, create a block or release one, and the data stays unchanged; they can edit again as soon as an administrator reactivates it, without signing in again. Administrators are not affected.

Specialist reads depend on the caller: an administrator lists and reads every specialist (any status) and an ophthalmologist only their own profile. `GET .../specialists/me` returns the profile bound to the signed-in ophthalmologist (`404` when they have not registered one yet, `403` for other roles); an ophthalmologist who lists the directory or reads another specialist gets `403`.

When an update changes a specialist's set of specialties, MS-MedicalProfessionals publishes `medp.specialist.specialties.changed` (specialist id, the new specialty ids, and a timestamp) on the `medp.events` exchange; updates that keep the same set publish nothing. Status changes keep publishing `medp.specialist.status.changed`.

MS-MedicalProfessionals and MS-Service-Catalog publish their events through a transactional outbox: the event is stored in the service's own `event_outbox` table in the same transaction as the change, and a dispatcher sends the pending rows in order, marking each one only after RabbitMQ confirms it. While the broker is down, changes still succeed and their events are sent when it returns. Delivery is at least once. Messages already queued in a broker whose disk is lost are not recovered, and published rows are deleted after seven days.

`GET /api/v1/medical-professionals/specialists/availability-stream` is a Server-Sent Events stream (`text/event-stream`) that announces agenda changes so clients can refresh what they show. It accepts `ADMIN` and `OPHTHALMOLOGIST` (`PATIENT` and `RECEPTIONIST` get `403`, anonymous callers `401`) and an optional `specialistId` filter (a malformed value gets `400`). An administrator may follow every specialist or one of them; an ophthalmologist must pass their own `specialistId` (without it, or with another one, `403`). `GET .../specialists/{specialistId}/available-slots` follows the same rule: an ophthalmologist only reads their own slots. Each `agenda-update` event carries `type` (`SCHEDULE_REPLACED`, `BLOCK_CREATED`, `BLOCK_RELEASED`, `SPECIALIST_REGISTERED`, `SPECIALIST_UPDATED`, or `SPECIALIST_STATUS_CHANGED`), `specialistId`, and `occurredAt`, and never the schedule or block details: re-read them through the REST endpoints. Events are not replayed, so clients refetch after every (re)connection. Idle connections receive a `heartbeat` comment every `MEDP_STREAM_HEARTBEAT_INTERVAL` (default `25s`) and are closed after `MEDP_STREAM_TIMEOUT` (default `30m`), after which the client must reconnect. Specialist, schedule, and block handlers announce each change on the `medp:agenda-updates` Redis channel, which every instance listens to, so clients receive it whichever instance handled the change; a Redis outage only loses the live notification. A browser `EventSource` cannot send headers, so it authenticates with the session cookie; other clients may send the bearer token.

`GET /api/v1/medical-professionals/specialists/{specialistId}/schedules` returns the weekly schedule (`specialistId` and `schedules[]` with `id`, `dayOfWeek`, `startTime`, `endTime`; an empty list when none was defined) and `GET .../specialists/{specialistId}/blocks` returns the blocks ordered by `startAt` with `id`, `blockType`, `startAt`, `endAt`, `reason`, `status`, `createdBy`, and `releasedAt`, optionally filtered with `?status=ACTIVE|RELEASED` (any other value gets `400`). Access matches the write endpoints, except that a deactivated ophthalmologist keeps reading: `ADMIN` reads any specialist and `OPHTHALMOLOGIST` only their own (`403` otherwise), while `PATIENT` and `RECEPTIONIST` get `403`, anonymous callers `401`, and an unknown specialist `404`.

### Local startup

Copy the `MEDP_*` names from `.env.example` to your local `.env` and fill in the values, then start the database from the repository root and run the service with the same values exported in the launch terminal.

```bash
export MEDP_DB_HOST=localhost
export MEDP_DB_PORT=5436
export MEDP_DB_NAME=ms_medp_db
export MEDP_DB_USER=ms_medp_user
export MEDP_DB_PASSWORD=ms_medp_pass
export MEDP_PORT=8082
docker compose --profile medp up -d --wait ms-medp-db
cd services/ms-medical-professionals
./mvnw spring-boot:run
```

Flyway applies the migrations on startup. Check `http://localhost:8082/actuator/health`: the `db` component must report `UP`.

## MS-Service-Catalog

MS-Service-Catalog (`services/ms-service-catalog`, package `org.foraf.srvc`) owns the ophthalmic service catalog and specialty master data. It uses Java 21, Spring MVC, and the Maven Wrapper, with a hexagonal layout: `domain` stays free of framework annotations, `application` holds the command and query handlers, and `infrastructure` holds the REST, gRPC, messaging, persistence, cache, and client adapters. It uses PostgreSQL 16 (`ms_service_catalog`) with Flyway, Redis, RabbitMQ (`ophthalmology.catalog.events` topic exchange), an internal gRPC server (`CatalogValidationService`), and Resilience4j (`specialistClient`: 1.5 s timeout, up to 2 retries with exponential backoff, circuit breaker at 50% failures with a 20 s open state) for calls to MS-Medical-Professionals.

`V1__init_schema.sql` creates `specialties`, `ophthalmic_services`, and `service_compatible_specialties` (plus `service_audit_log`, dropped later), and `V3__single_standard_price.sql` adds the single standard price (see below). `V7__drop_unused_audit_and_price_history.sql` drops `service_audit_log` and `catalog_price_history`, which nothing read. `V4__seed_initial_services.sql` loads the eleven initial services and leaves existing rows with the same code or name untouched:

- `code` and `name` are unique and must be non-empty and trimmed on both `specialties` and `ophthalmic_services`.
- `ophthalmic_services` enforces `duration_minutes > 0`, and references its primary specialty with `ON DELETE RESTRICT`.
- `service_compatible_specialties` has the composite key `(service_id, specialty_id)`; its rows are removed with the service.
- There are no foreign keys or other coupling to the MS-MedicalProfessionals database.

`V2__seed_base_specialties.sql` seeds five specialties (`GENERAL`, `RETINA`, `GLAUCOMA`, `CORNEA`, `PEDIATRIC`) with fixed ids, so other microservices can reference them by id. The domain layer (`OphthalmicService`) rejects invalid data before it reaches the database: codes are stored trimmed and uppercase, and repeating an unchanged update or status is a no-op.

Security validates MS-Auth RS256 JWTs locally from the header or the session cookie, and then asks MS-Auth at `SRVC_AUTH_BASE_URL` (`GET /api/auth/session`, answers are remembered for `SRVC_AUTH_SESSION_CACHE_TTL`, 3 seconds by default) whether the session is still active, so a signed-out token gets `401` on REST endpoints, streams and gRPC calls; if MS-Auth cannot answer, REST calls get `503` and no token is accepted (internal service tokens belong to no session and are not checked). The `ADMINISTRATOR` role is exposed as `ROLE_ADMIN`; `RECEPTIONIST` is read-only for services (a receptionist only manages the standard price, see below); requests without a token are `PUBLIC` and can only read `GET /api/v1/**`; any other `/api/v1/**` call needs `ADMIN`. The `/internal/v1/services/...` calls of other services take the shared secret, and the rest of `/internal/v1/**` needs `INTERNAL_SERVICE` (MS-Auth does not issue that role yet). `X-Correlation-Id` is propagated to the logs and echoed in the response.

Copy the `SRVC_*` names from `.env.example` to your local `.env` and fill in the values (set `SRVC_JWT_PUBLIC_KEY_B64` to the same value as `AUTH_JWT_PUBLIC_KEY_B64`), then start the dependencies and the service from the repository root with the same values exported in the launch terminal:

```bash
set -a
. ./.env
set +a
docker compose --profile srvc up -d --wait ms-srvc-db ms-srvc-redis ms-medp-rabbitmq
cd services/ms-service-catalog
./mvnw -B -DskipTests package
java -jar target/ms-service-catalog-1.0.0-SNAPSHOT.jar
```

The catalog API lives under `/api/v1`: `GET /services` and `GET /specialties` are public, while `PATCH /services/{id}/status` (`{"active": true|false}`) requires `ADMIN`. Services and their compatible specialties come from the seed migrations. Only `ADMIN` sees inactive services and specialties. Errors are RFC 7807 responses: `400` (invalid input), `401`/`403` (security), and `404` (unknown service). After a status change commits, the service evicts the Redis key `catalog:service:{id}:specialists` and publishes `catalog.service.status-changed` on `ophthalmology.catalog.events`; the message carries the full service state, and a Redis outage is logged without failing the request.

The foundation charges one estimated price for every service, so it is not stored per service. `V3__single_standard_price.sql` creates `catalog_standard_price` (a single row, seeded with the most frequent price already in the catalog or `0.00`) and `catalog_price_history` (dropped by `V7`), and drops `ophthalmic_services.price`. `GET /api/v1/catalog/price` returns `{ price, updatedBy, updatedAt }` and `PUT /api/v1/catalog/price` with `{ "price": 25.00 }` changes it (`0` to `99999999.99` with at most two decimals, `400` otherwise); both need `ADMIN` or `RECEPTIONIST` (`401` without a session, `403` for other roles) and repeating the current price is a no-op. Every service response, the `catalog.service.status-changed` events, and the gRPC validation response keep a `price` field that always carries the current standard price; `PATCH /services/{id}/status` takes no price. A price change is announced to the open staff screens: `GET /api/v1/catalog/price/stream` is a Server-Sent Events stream (`ADMIN`, `RECEPTIONIST`, or `OPHTHALMOLOGIST`) that emits `price-update` events without the price, and `service-update` events when a service is activated or deactivated, so clients read again what they may see; the Desktop service list, profile, and specialist directory follow it. Instances share them through the `srvc:price-updates` and `srvc:service-updates` Redis channels, and `SRVC_STREAM_TIMEOUT` / `SRVC_STREAM_HEARTBEAT_INTERVAL` default to `30m` / `25s`.

Compatibility reads need a session from an `ADMIN` user (anonymous callers get `401`, other roles `403`, including ophthalmologists and patients): `GET /api/v1/services/{serviceId}/specialists` lists the active specialists able to perform a service (those holding its primary or any compatible specialty). Service responses now include `compatibleSpecialtyIds`. Specialists are read from MS-Medical-Professionals with the caller's own token; if it cannot answer and nothing is cached, the response is `503`, and a `403` from it is returned as `403`. Results are cached in Redis (`catalog:service:{id}:specialists`) for `srvc.cache.compatibility-ttl` (10 minutes). The catalog consumes the `medp.events` exchange through the `catalog.medp-events` queue: `medp.specialist.status.changed` and `medp.specialist.specialties.changed` evict every service's specialist list, and a status change of a service evicts its own entry.

The catalog's unit tests live in `services/ms-service-catalog/src/test/java/org/foraf/srvc/unit` and run with `./mvnw -Dtest='*UnitTest' test` (no infrastructure needed) and in the `Backend UT` workflow.

Flyway applies the migration on startup. The service listens on `SRVC_PORT` (default `8083`). `http://localhost:8083/actuator/health` reports health with `liveness` and `readiness` probes, and `http://localhost:8083/actuator/prometheus` exposes the Micrometer metrics. The readiness probe includes the `db`, `redis`, and `rabbit` components. The gRPC server listens on `SRVC_GRPC_PORT` (default `9093`); gRPC calls need a valid MS-Auth JWT in the `authorization: Bearer` metadata (`UNAUTHENTICATED` otherwise) from a role allowed for the called operation (`PERMISSION_DENIED` otherwise); validation accepts `ADMINISTRATOR`, `RECEPTIONIST`, or `INTERNAL_SERVICE`. The same token is relayed to MS-Medical-Professionals for its read-only specialist lookup.

`CatalogValidationService.ValidateServiceAndSpecialist(service_id, specialist_id)` answers whether a specialist can perform a service. A service lists a primary specialty and optional compatible specialties (`compatibleSpecialtyIds`, stored in `service_compatible_specialties`); a specialist is compatible when it is active and holds any of them. The response carries `valid`, a `rejection_reason` (`SERVICE_NOT_FOUND`, `SERVICE_INACTIVE`, `SPECIALIST_NOT_FOUND`, `SPECIALIST_INACTIVE`, `SPECIALTY_MISMATCH`, or `SERVICE_NOT_SELECTED`), and the service `duration_minutes`, `price`, and `service_name` whenever the service exists. A missing or inactive service is rejected without calling MS-Medical-Professionals. The specialist is read from MS-Medical-Professionals (`SRVC_MEDP_BASE_URL`) with the caller's own token, on a virtual thread, under the `specialistClient` Resilience4j policies; when it cannot answer, the call ends with `UNAVAILABLE`, and malformed ids end with `INVALID_ARGUMENT`. MS-Medical-Professionals hides inactive specialists from `PATIENT` callers, so for them an inactive specialist is reported as `SPECIALIST_NOT_FOUND`.

`CatalogValidationService.ListServicesBySpecialties(specialty_ids)` returns the active services (`id`, `code`, `name`, `duration_minutes`) whose primary or compatible specialty is one of the requested ids; every role the validation accepts, plus `OPHTHALMOLOGIST`, may call it. MS-Medical-Professionals is its consumer: `GET /api/v1/medical-professionals/specialty-services?specialtyIds=<uuid>,<uuid>` (same two roles, at most 20 ids) relays the caller's token to the catalog at `MEDP_SERVICE_CATALOG_GRPC_ADDRESS` (default `localhost:9093`, `ms-service-catalog:9093` in Compose) under the `serviceCatalogGrpc` time limit, retry, and circuit breaker, and answers `503` when the catalog cannot. The Desktop profile screen uses it to show, read-only, the services of the checked specialties. `CatalogValidationService.ListSpecialties(specialty_ids)` returns `id`, `name` and `active` of the requested specialties, or of all of them when none is given, for the same roles as `ListServicesBySpecialties`; MS-Medical-Professionals uses it to validate and name the specialties of a profile. `CatalogValidationService.GetStandardPrice()` returns the standard price as `amount_cents` and `currency` (`USD`) to any signed-in user, patients included, because MS-Payments reads it while a patient pays. Patients are not accepted by any other gRPC method. MS-Medical-Professionals keeps a copy of `catalog_validation.proto`; change both together. In AWS QA an internal Application Load Balancer on port 9093 with an HTTPS listener carries this traffic and only MS-Medical-Professionals may reach it.

A specialist may narrow what they attend: profile create and update accept an optional `serviceIds` (each an active service of the selected specialties, otherwise `400`), stored in `specialist_services` (`V6__create_specialist_services.sql`). Omitting it keeps the current selection, except for services the new specialties no longer cover; an empty list, the default, means every service of their specialties, including ones added later. Specialist responses carry `services` (`id`, `name`; the name is null when the catalog cannot provide it). The selection decides catalog compatibility, gRPC validation, and available slots, and changing it publishes `medp.specialist.specialties.changed` and evicts the cached slots. Desktop offers the checkboxes in the profile and shows a "Servicios" column in the specialist directory.

MS-Service-Catalog offers them `GET /internal/v1/services/{id}`, the details of a service even when it is deactivated, and `GET /internal/v1/services/{id}/specialists`, the active specialists that can attend a service (`SRVC_INTERNAL_SHARED_SECRET`; it asks medical professionals with `SRVC_MEDP_INTERNAL_SHARED_SECRET`). When a specialist's status or specialties change, it drops what it cached and then announces it on `GET /api/v1/services/stream`, so open booking screens read the specialists again.

Other services of the platform read `GET /internal/v1/medical-professionals/specialists?ids=` and `.../specialists/{id}/available-slots` with the `X-Internal-Secret` header (`MEDP_INTERNAL_SHARED_SECRET`; empty turns them off). With `MEDP_SCHEDULE_EVENTS_ENABLED=true`, a new schedule block and a deactivation are also published to the Kafka topic `medp.schedule.events` for MS-Appointments.

Available slots are cached for ten minutes. MS-MedicalProfessionals consumes `catalog.service.status-changed` from `ophthalmology.catalog.events`, so a changed service drops its cached slots for every specialist, and the service data kept for catalog outages, without waiting for that expiry. The slots go through the durable queue `medp.catalog-events` (`MEDP_CATALOG_EVENTS_QUEUE`), which keeps the events while the service is down; each instance also has a temporary queue of its own for the data it holds in memory. A RabbitMQ outage does not fail the slots endpoint, it only delays the refresh.

## MS-Appointments

MS-Appointments (`services/ms-appointments`, port `8084`, database `appt`) books, reschedules and cancels appointments and follows each one on its day. It uses Java 21, PostgreSQL 16 and Kafka. In QA it runs as one ECS Fargate task with its own RDS database and a Kafka broker on EC2; see the [Terraform guide](terraform/environments/qa/README.md#appointments-kafka-and-the-calls-between-services).

It asks MS-Service-Catalog which specialists attend a service, MS-MedicalProfessionals for their working hours and names, and MS-Patients for patient profiles. It receives schedule changes from the Kafka topic `medp.schedule.events` and publishes `appointments.events`, which no service consumes yet.

### Screens

| Client | Role | Screen | What it does |
| --- | --- | --- | --- |
| Web and Android | Patient | `Reservar cita` | Book step by step: service, specialist and time. The time is held for a few minutes until it is confirmed |
| Web and Android | Patient | `Mis citas` | See the code of an appointment, reschedule it or cancel it |
| Desktop | Receptionist, administrator | `Gestión de citas` | Reception books, checks in (by patient name or code), records who left without being seen and reschedules; the administrator handles the changes past the deadline |
| Desktop | Receptionist, administrator | `Agenda del día` | Today's appointments and waiting queue, live and read only |
| Desktop | Ophthalmologist | `Mi agenda` | Their own appointments; start and finish each consultation |
| Desktop | Administrator | `Reglas de citas` | Hold time, notice, booking horizon, change deadline, reschedules and check-in window |

Each specialist attends Monday to Friday within the clinic hours, which the administrator sets (08:00 to 15:00 by default), and can deactivate days, shorten hours or block them. Booked appointments affected by those changes, or by a service the specialist no longer performs, are flagged so they can be rescheduled. The same happens with a deactivated specialist while somebody else attends the service. The appointments of a deactivated service, or of a service nobody attends any more, are cancelled by the clinic: what was paid is refunded and the patient is told why (`clinicCancellation`). A consultation nobody finishes is closed when the clinic day ends. An appointment keeps the name of its service after the service is deactivated.

### API

| Path under `/api/v1/appointments` | Use |
| --- | --- |
| `GET /specialists`, `GET /availability` | Who attends a service and the free times |
| `POST /holds`, `DELETE /holds/{id}`, `POST /{id}/confirm` | Hold a time (with `Idempotency-Key`), release it and confirm it |
| `GET /me`, `GET /{id}`, `POST /{id}/cancel`, `PATCH /{id}/schedule` | Read, cancel and reschedule |
| `POST /check-in`, `POST /{id}/check-in`, `/not-attended`, `/left`, `/start`, `/complete` | What happens on the day |
| `GET` and `PUT /settings`, `GET /flagged`, `GET /patients` | Rules, appointments to move and patient search |
| `POST /graphql` | `dayBoard` and `waitingQueue` |
| `GET /stream`, `GET /availability/stream` | Live updates (server-sent events) |

A missing check-in becomes a no-show on its own, and a flagged appointment that nobody moves is cancelled 15 minutes after its time. Confirming, cancelling and rescheduling publish an event with identifiers only, through an outbox that keeps it while Kafka is down.

### Run it locally

Fill the `APPT_*` names and the shared secrets `SRVC_INTERNAL_SHARED_SECRET`, `MEDP_INTERNAL_SHARED_SECRET` and `PATIENTS_INTERNAL_SHARED_SECRET` in `.env`, and set `MEDP_SCHEDULE_EVENTS_ENABLED=true` so that blocked days and hours reach the appointments. Then start the four profiles:

```powershell
docker compose --profile patients --profile medp --profile srvc --profile appt up --build -d --wait
```

Starting everything at once loads the machine, and the first build takes several minutes. If the command stops on an unhealthy service, start the slowest ones first and then the rest:

```powershell
$P = "--profile","patients","--profile","medp","--profile","srvc","--profile","appt"
docker compose @P up -d --wait kafka ms-medp-rabbitmq n8n
docker compose @P up -d --wait
```

Add `"--profile","pay"` to run MS-Payments too. Check `http://localhost:8084/actuator/health`.

MS-Appointments keeps the payment status published on the Kafka topic `payments.events` (each event once) and shows it in its views. A payment confirms the held appointment; one that arrives after the slot was released is published as `AppointmentPaymentNotApplied`, to be refunded. With `APPT_PAYMENT_REQUIRED=true` (default `false`) an appointment with a price above 0.00 is confirmed only by its payment.

MS-Payments uses, with `APPT_INTERNAL_SHARED_SECRET` in `X-Internal-Secret` (empty turns them off), `GET /internal/v1/appointments/{id}/payability` (only a held, unpaid appointment is payable) and `POST /internal/v1/appointments/{id}/hold-extension` with `{"reason":"PAYING"}` (10 minutes) or `{"reason":"FAILURE"}` (30). `DELETE /internal/v1/appointments/{id}/hold` releases the slot when the patient gives the payment up. A client that cannot reach Payments calls `POST /api/v1/appointments/holds/{id}/payment-failure`, accepted only if the server cannot reach it either. No-shows and not attended appointments are published as `AppointmentNoShow` and `AppointmentNotAttended`. Events carry the appointment time, and a cancellation also its cause (`PATIENT`, `CLINIC` or `NOT_RESCHEDULED`); MS-Payments refunds or forfeits the payment from them (see `docs/payments.md`).

## MS-Payments

MS-Payments (`services/ms-payments`, port `8085`) handles online and counter payments, refunds and receipts. It uses Java 21, Amazon DynamoDB, S3 and a Lambda function that draws the receipt PDF. In QA it runs as one ECS Fargate task (see the [Terraform guide](terraform/environments/qa/README.md#payments)). Its endpoints and rules are in [docs/payments.md](docs/payments.md).

Web and Android patients pay by card inside `Mis citas` and see their receipts in `Mi dinero`; reception charges and returns cash in `Caja`, and the administrator approves refunds of missed appointments in `Reembolsos por autorizar`.

Requests need an MS-Auth token; each route under `/api/v1/payments` accepts only its roles, and only the Stripe webhook and the receipt check are public. Kafka and RabbitMQ are shared with the other services.

Run it with DynamoDB Local; the service creates its tables at startup (`PAY_DYNAMODB_CREATE_TABLES`):

```bash
docker compose --profile pay up -d --build
```

Each payment change is one DynamoDB transaction: an appointment has a single active payment, a repeated request (same idempotency key) returns the same one, and cash movements are only added. `npm test` checks this against DynamoDB Local in a temporary container. Movements are grouped by clinic day (`PAY_CLINIC_ZONE`, default `America/Guayaquil`).

Online payments go through a gateway chosen with `PAY_GATEWAY`: `fake` (default, no money moves) or `stripe`, which only accepts a test key (`PAY_STRIPE_SECRET_KEY`). Stripe reports results to `POST /api/v1/payments/webhooks/stripe`, accepted only when signed with `PAY_STRIPE_WEBHOOK_SECRET`. An attempt nobody finishes is cancelled after 10 minutes (`PAY_PAYMENT_TIMEOUT`). To receive the notices locally:

```bash
stripe listen --forward-to localhost:8085/api/v1/payments/webhooks/stripe --events payment_intent.succeeded,payment_intent.payment_failed,payment_intent.canceled
```

## MS-Medical-Records

MS-Medical-Records (`services/ms-medical-records`, port `8086`) keeps the clinical record of each consultation, with its own PostgreSQL database. It runs locally with the `mrec` Compose profile and is not deployed to QA yet. Its routes and rules are in its [README](services/ms-medical-records/README.md).

## MS-Patients

MS-Patients uses Java 21, Spring MVC, and PostgreSQL 16. Flyway creates `public.patient_profiles` and `public.outbox` in the `ms_patients` database. The account reference is a UUID matching `ms_auth.users.id` and is unique per profile. Each Ecuadorian cédula is stored as text, checked with modulo 10, unique, and immutable. The profile requires a name, birth date, normalized Ecuadorian mobile number (`+5939XXXXXXXX`), and a Gmail, Hotmail or Outlook contact email. Address is optional.

For other services it offers `GET /internal/v1/patients/search?term=` (whole cédula or part of the name, at most 10) and `GET /internal/v1/patients/names?ids=`, both with the `X-Internal-Secret` header (`PATIENTS_INTERNAL_SHARED_SECRET`; empty turns them off). The `patientId` they return is the patient's account id.

### Welcome-event webhook

Set `PATIENTS_WEBHOOK_ENABLED=true`, `PATIENTS_WEBHOOK_URL` to the n8n webhook URL, and
`PATIENTS_WEBHOOK_TOKEN` to the shared token. Configure n8n Header Auth with
`Authorization` as the header name and `Bearer <token>` as its value. Use HTTPS
outside local development.

The dispatcher posts JSON with `eventId`, `name`, and `contactEmail`. It uses a
2-second connection timeout and waits up to 5 seconds for a response. Network
failures, non-2xx responses, and invalid acknowledgments keep the event `PENDING`
and retry indefinitely using the same `eventId`. Retry delays grow from 5
seconds to a 60-second cap; an exhausted attempt never discards the outbox row.

The outbox row becomes `ACKNOWLEDGED` only when n8n returns a 2xx response with
JSON `{"eventId":"<matching-id>","status":"SENT"}` after SMTP succeeds. The n8n
workflow remembers completed event IDs and acknowledges duplicates without
resending, covering the case where SMTP succeeded but the HTTP response was lost.

#### n8n welcome workflow

Docker Compose starts n8n with the `patients` profile. On first start it imports
`integrations/n8n/patient-welcome-email-workflow.json`, configures the Header Auth
credential and both senders, publishes the workflow, and serves the UI on
`http://localhost:5678`.

Set `PATIENTS_WEBHOOK_ENABLED=true`,
`PATIENTS_WEBHOOK_URL=http://n8n:5678/webhook/welcome`, and
`PATIENTS_WEBHOOK_TOKEN`. The workflow picks the sender by the recipient's domain:

| Recipient | Sender | Settings |
| --- | --- | --- |
| `gmail.com` | Gmail | `N8N_GMAIL_SENDER_EMAIL` and `N8N_GMAIL_BOOTSTRAP_CREDENTIAL` (app password) |
| `outlook.com`, `hotmail.com` | Outlook/Hotmail | `N8N_HOTMAIL_OUTLOOK_SENDER_EMAIL` and a **Microsoft Outlook OAuth2 API** credential |
| Any other | None; the event is acknowledged | |

Connect the Outlook mailbox once in the n8n editor: open the `FORAF Outlook
OAuth2` credential that the first start creates (scopes `openid offline_access
Mail.Send`; store the OAuth client secret in n8n).

The recipient is the patient's `contactEmail`; the workflow does not read `$env`.

For a local JVM instead of Compose, set
`PATIENTS_WEBHOOK_URL=http://localhost:5678/webhook/welcome`, run
`.\scripts\start-n8n-local.ps1`, and configure the workflow/credentials manually in
the UI. For Gmail use Header Auth (`Authorization: Bearer <PATIENTS_WEBHOOK_TOKEN>`)
and SMTP (`smtp.gmail.com`, port `465`, SSL/TLS, the sender address and app
password). For Outlook create/connect a **Microsoft Outlook OAuth2 API**
credential (scopes `openid offline_access Mail.Send`).
In n8n 2.x activate the workflow and publish the production version.

Create a patient profile with a valid contact email and verify that the welcome
email arrives and that `public.outbox` transitions to `ACKNOWLEDGED`. The
acknowledgment now follows a successful SMTP/Outlook send, not merely webhook
receipt.

#### QA welcome email configuration

In the GitHub `QA` environment set `N8N_ENABLED=true` and:

| Kind | Name |
| --- | --- |
| Secret | `N8N_GMAIL_SENDER_EMAIL` |
| Secret | `N8N_HOTMAIL_OUTLOOK_SENDER_EMAIL` |
| Secret | `N8N_GMAIL_BOOTSTRAP_CREDENTIAL` (Gmail app password) |
| Secret | `N8N_OUTLOOK_HOTMAIL_BOOTSTRAP_CREDENTIAL` |

For the last one, connect the Outlook credential in the local Compose n8n editor
and run `.\scripts\publish-qa-outlook-credential.ps1 -Repository <org>/<repo>`.
It exports the decrypted credential and stores the secret; the next deploy
detects it and rewrites the n8n runtime secret.

On first boot QA imports the credential and points the workflow at it. Later
deploys and container restarts keep the credential already stored in n8n, so a
token that n8n refreshes is never overwritten; the secret is only read when the
credential is missing. The welcome email is sent to the patient's registered
`contactEmail`. See the
[Terraform README](terraform/environments/qa/README.md#seed-the-microsoft-sender-in-qa) for the
direct Terraform flow.

### MS-Patients k6 tests

The load scenario prepares one isolated MS-Auth account per virtual user before
measurement, then creates one profile per account and repeatedly reads and edits
that profile. Setup traffic is excluded from k6 thresholds. Test accounts,
profiles, and acknowledged outbox events remain in the local database; use a
fresh `PATIENTS_LOAD_RUN_ID` when intentionally repeating a run.

The load scenario must not send email. Point `PATIENTS_WEBHOOK_URL` at the
no-email test sink, which returns a synthetic `SENT` acknowledgment without
delivering anything, so the outbox event is acknowledged instead of left
pending. Do not use this sink outside tests. Configure the following local-only values
in the repository-root `.env` (replace both placeholders; do not put real
credentials in `.env.example`):

```dotenv
PATIENTS_LOAD_AUTH_PASSWORD=replace-with-a-private-password-of-15-or-more-characters
GMAIL_RECIPIENT_EMAIL=your-dedicated-test-inbox@gmail.com
```

The password is used to register the synthetic MS-Auth accounts and must be
15-128 characters. `GMAIL_RECIPIENT_EMAIL` must be a Gmail inbox you control; the
test script creates plus aliases for profile contact addresses. This variable
is only the k6 address base; n8n still sends to each profile's `contactEmail`.
Load mode uses the configured webhook URL, so it does not send those messages
when that URL is a no-email sink. The local stack must also have
the MS-Auth JWT key pair and `PATIENTS_WEBHOOK_TOKEN` configured as described
under [Run MS-Patients locally](#run-ms-patients-locally).

Compose defaults are `PATIENTS_LOAD_USERNAME_PREFIX=patload`,
`PATIENTS_LOAD_MAX_VUS=5`, `PATIENTS_LOAD_RAMP_DURATION=5s`,
`PATIENTS_LOAD_STEADY_DURATION=10s`, `PATIENTS_LOAD_P95_THRESHOLD_MS=1000`,
and `PATIENTS_LOAD_ERROR_RATE_THRESHOLD=0.01`. These can be overridden in the
local `.env`; a run ID is generated automatically unless
`PATIENTS_LOAD_RUN_ID` is set.

Run the local load test with the Patients webhook pointed at the no-email sink:

```powershell
docker compose --profile patients --profile load-test run --rm ms-patients-k6
```

This does not edit the n8n workflow or its Gmail credentials. Compose may leave
the dependency containers running after k6 exits. Restore the normal n8n
destination from `.env` after the load test:

```powershell
docker compose --profile patients up -d ms-patients
```

By default, this ramps to five users, holds for ten seconds, and checks p95 and
failure-rate thresholds for create, read, and edit separately. k6 writes
`artifacts/load-tests/ms-patients/summary.json`. The account setup endpoint and
MS-Auth session validation remain dependencies of this test, but account
registration and login are not included in the measured request metrics.

The separate `welcome-smoke` mode creates one profile and queues exactly one
welcome event to the configured Gmail address. It uses the regular n8n webhook,
not the no-email sink. Confirm `PATIENTS_WEBHOOK_ENABLED=true`, the n8n/Gmail
configuration (`N8N_GMAIL_SENDER_EMAIL` and `N8N_GMAIL_BOOTSTRAP_CREDENTIAL`), and the dedicated
test inbox above. Run with the regular n8n webhook:

```powershell
docker compose --profile patients --profile load-test run --rm -e PATIENTS_LOAD_MODE=welcome-smoke ms-patients-k6
```

This mode sends one real email per run; k6 verifies profile creation and the
queued event, while inbox delivery must be confirmed manually. No `.env` mode
change is needed. The load run leaves one account/profile per VU and the smoke
leaves one more account/profile; neither test deletes its data.

### Run MS-Patients locally

#### Docker Compose

From the repository root, configure the local `.env` with the MS-Auth RS256 key pair described under [JWT signing keys](#jwt-signing-keys-rs256). Do not copy local credentials into `.env.example`. Compose passes the signing keys to MS-Auth and the public key to MS-Patients, which validates JWTs locally. Start MS-Patients and its dependencies with:

```sh
docker compose --profile patients up --build -d --wait
docker compose ps
```

This starts MS-Auth, both PostgreSQL instances, n8n, and the web container. MS-Patients connects to `ms-patients-db:5432` and `n8n:5678` on the Compose network. It validates each JWT with the public key and then confirms with MS-Auth that the session is still active. Access the Patients API on `http://localhost:8081` and the n8n UI on `http://localhost:5678` by default. The published ports can be changed with `PATIENTS_PORT` and `N8N_PORT`.

The Web container forwards `/api/patients` and its subpaths to MS-Patients on port `8081` inside Compose. Vite forwards the same paths to the local `PATIENTS_PORT`. Both serve the API on the frontend's origin, including the Web app loaded by the Android APK.

#### Local JVM

Install Java 21 and start Docker with Compose for PostgreSQL. Before starting the JVM, export the MS-Patients variables below in the launch terminal, using the values from your local `.env`. Stop the containerized MS-Patients or choose another `PATIENTS_PORT` if its HTTP port is already in use.

| Variable | Example local value |
|---|---|
| `PATIENTS_DB_HOST` | `localhost` |
| `PATIENTS_DB_PORT` | `5435` |
| `PATIENTS_DB_NAME` | `ms_patients` |
| `PATIENTS_DB_USER` | `ms_patients_user` |
| `PATIENTS_DB_PASSWORD` | Use the same value as PostgreSQL. The example uses `ms_patients_pass`. |
| `PATIENTS_PORT` | `8081` |
| `PATIENTS_JWT_PUBLIC_KEY_B64` | The same base64-encoded public key as `AUTH_JWT_PUBLIC_KEY_B64` |

MS-Patients verifies token signatures with the public key, never receives the private key, and asks MS-Auth at `PATIENTS_AUTH_BASE_URL` (default `http://localhost:8080`) whether the session is still active. When running outside Compose, set `PATIENTS_JWT_PUBLIC_KEY_B64` to the value of `AUTH_JWT_PUBLIC_KEY_B64`. The issuer, audience, and key id default to `ms-auth`, `foraf-date`, and `primary`, matching MS-Auth; override them only if you changed the MS-Auth values.

In Bash, run these commands from the repository root with your local values.

```bash
export PATIENTS_DB_HOST=localhost
export PATIENTS_DB_PORT=5435
export PATIENTS_DB_NAME=ms_patients
export PATIENTS_DB_USER=ms_patients_user
export PATIENTS_DB_PASSWORD=ms_patients_pass
export PATIENTS_PORT=8081
export PATIENTS_JWT_PUBLIC_KEY_B64='<same-public-key-as-in-.env>'
docker compose up -d --wait ms-patients-db
cd services/ms-patients
./mvnw verify
java -jar target/ms-patients-1.0.0-SNAPSHOT.jar
```

In Windows PowerShell, run the equivalent commands from the repository root.

```powershell
$env:PATIENTS_DB_HOST = 'localhost'
$env:PATIENTS_DB_PORT = '5435'
$env:PATIENTS_DB_NAME = 'ms_patients'
$env:PATIENTS_DB_USER = 'ms_patients_user'
$env:PATIENTS_DB_PASSWORD = 'ms_patients_pass'
$env:PATIENTS_PORT = '8081'
$env:PATIENTS_JWT_PUBLIC_KEY_B64 = '<same-public-key-as-in-.env>'
docker compose up -d --wait ms-patients-db
Set-Location services/ms-patients
.\mvnw.cmd verify
java -jar target/ms-patients-1.0.0-SNAPSHOT.jar
```

### Health checks

On the first startup with an empty database, Flyway applies migrations `V1` to `V6`. In a second terminal, run `curl -i http://localhost:8081/actuator/health` (use `curl.exe` in Windows PowerShell). Expect HTTP `200` with both `status` and `components.db.status` set to `UP`.

| Endpoint | Checks |
|---|---|
| `/actuator/health` | Overall health and PostgreSQL status |
| `/actuator/health/readiness` | Application readiness and PostgreSQL connectivity |
| `/actuator/health/liveness` | Application liveness |

If PostgreSQL becomes unavailable after startup, overall health and readiness return HTTP `503` with `components.db.status` set to `DOWN`. The Maven verification suite starts a fresh PostgreSQL 16 container, runs Flyway, and checks the health endpoints and profile constraints.

### Patient session validation

Call `GET http://localhost:8081/api/patients/me` with the session cookie. MS-Patients validates the RS256 signature and JWT claims, then checks the active session with MS-Auth through `GET /api/auth/patients/me`. The response includes `mobileNumber` in local format (`09XXXXXXXX`).

| Response | Meaning |
|---|---|
| `200` | The validated patient's stored profile |
| `401 UNAUTHENTICATED` | Missing, malformed, expired, wrongly signed, or invalid bearer token |
| `403 FORBIDDEN` | Token belongs to a role without patient access |
| `404 PROFILE_NOT_FOUND` | Valid patient token with no profile yet |

MS-Auth is the source of truth for revocations. Both services reject a revoked JWT immediately with HTTP 401. If MS-Patients cannot confirm the session because Auth is unavailable, it returns `503 SESSION_UNAVAILABLE`.

Run the Auth `PatientSignInIntegrationTest` and Patients `MsPatientsApplicationTest` with Maven and Docker for verification. They cover JWT claims, local rejection of invalid or expired JWTs, role restriction, and profile selection by account UUID.

### Create a patient profile

Send `POST /api/patients` with the session cookie, `X-Session-Request: 1` and `Content-Type: application/json`.

```json
{
  "fullName": "Ana María Vera",
  "identificationNumber": "0100000017",
  "birthDate": "1996-08-12",
  "mobileNumber": "0991234567",
  "contactEmail": "ana@gmail.com",
  "address": "Quito, Ecuador"
}
```

A Gmail, Hotmail or Outlook contact email is required when the profile is created; address is optional. The cédula keeps leading zeros and must pass the check digit validation. Enter the mobile number as `09XXXXXXXX` or `+5939XXXXXXXX`. Both are stored as `+5939XXXXXXXX`. The validated token provides the owner. On success, the API returns `201 Created` with `{"fullName":"Ana María Vera","welcomeStatus":"PENDING"}` and `Location: /api/patients/me`.

| Response | Meaning |
|---|---|
| `400 REQUIRED` / `400 INVALID_FIELD` | Missing or invalid field. The response includes its name in `field`. |
| `400 MALFORMED_REQUEST` | Unreadable JSON payload |
| `409 PROFILE_EXISTS` | The account already has a profile |
| `409 ID_ALREADY_USED` | A profile already uses the cédula |

The profile and its pending welcome event are written atomically. The event contains the name and the contact email. A dispatcher delivers it to n8n after commit. The profile keeps its mobile number for application purposes, but it is not used in the welcome-email event.

### Edit the current patient profile

Send `PATCH /api/patients/me` with the session cookie, `X-Session-Request: 1` and `Content-Type: application/json`. The editable fields are `mobileNumber`, `contactEmail` and `address`. Omitted fields keep their values. Use `null` to clear email or address.

```json
{ "mobileNumber": "0981234567", "address": null }
```

A successful edit returns `200` with the same profile shape as `GET /api/patients/me`. Edits preserve the welcome event recorded at creation. The cédula, name, birth date, and account association are read-only. Each request applies all submitted changes together after validation.

| Response | Meaning |
|---|---|
| `400 EMPTY_PATCH` | No fields were submitted |
| `400 INVALID_FIELD` | An unknown field or invalid value was submitted |
| `403 READ_ONLY_FIELD` | A protected field was submitted |
| `401 UNAUTHENTICATED` | Missing, invalid, or expired bearer JWT |
| `404 PROFILE_NOT_FOUND` | Valid patient session with no profile |

### Verify the containerized API

Register and sign in on `localhost:8080`, then use the same cookie jar for Patients on `localhost:8081`. Start with a fresh test account and unused synthetic identification number.

| Request | Expected result |
|---|---|
| `GET /api/patients/me` before creating a profile | `404 PROFILE_NOT_FOUND` |
| `POST /api/patients` with the example profile above | `201` with `welcomeStatus: PENDING` |
| Repeat the POST for the same account | `409 PROFILE_EXISTS` |
| Reuse that cédula with a second account | `409 ID_ALREADY_USED` |
| `GET /api/patients/me` and then `PATCH /api/patients/me` | `200` and the edited contact fields |
| Submit a cédula change in PATCH | `403 READ_ONLY_FIELD` |
| Replay the cookie after `POST /api/auth/logout` | Both services return HTTP 401 before the JWT expires |

### Complete a profile in the patient app

Start the stack with the `patients` profile and the MS-Auth JWT key pair configured. Sign in on Web or Android with a test patient who has no profile and open **Mis datos**. **Completa tu perfil** appears after MS-Patients reports `PROFILE_NOT_FOUND`. Fill the form and select **Guardar mi perfil**; reload the page to check that the saved data is shown. Field errors appear beside their inputs, and connection errors keep the draft available for retry.

## React Web Client

`clients/web/` is a Vite + React + TypeScript patient client: account, profile, booking (`/bienvenida/reservar`) and the patient's appointments (`/bienvenida/mis-citas`). Node 20.19+ and npm are required. The interface is in Spanish; code identifiers and API field names stay in English. Where each kind of file goes is described in [`clients/README.md`](clients/README.md); unit tests are in `clients/web/tests/` and browser tests in `tests/e2e/web/`.

```bash
npm ci
npm run dev --workspace foraf-date-web
```

Vite reads the repository-root `.env` through `envDir: '../..'`. Set `VITE_API_BASE_URL` in the local `.env`; set `VITE_PATIENTS_API_BASE_URL` only when the patient API is on a different origin, otherwise the client falls back to `/api/patients`. Only `VITE_`-prefixed variables are exposed to the browser, so database credentials are not sent to the client. Open `http://localhost:5173/` with MS-Auth running on port 8080. The dev server proxies `/api/patients` to the local Patients port and the remaining `/api` paths to `http://localhost:8080`; registration posts to `/api/auth/patients/registration`, sign-in to `/api/auth/patients/login`, identity to `/api/auth/patients/me` and sign-out to `/api/auth/logout`.

The registration form validates the same rules as MS-Auth, shows field and form errors in Spanish, keeps the username after a connection failure so the request can be retried, and redirects to `/iniciar-sesion` with a temporary `Cuenta creada` notice after success.

`react-router-dom` redirects `/` to `/bienvenida`, which goes to `/iniciar-sesion` when there is no active session; `/registro` is the registration page and unknown paths show a not-found page.

The server sets the session cookie and returns the username. The private view calls `GET /api/auth/patients/me` with credentials to restore the identity. Missing, invalid and expired sessions return to sign-in. Logout revokes the session and clears the cookie. If the server cannot be reached, the UI allows retrying logout.

Sign-in errors use the MS-Auth codes: `INVALID_CREDENTIALS` → `El usuario o la contraseña no son correctos.`, `ACCOUNT_INACTIVE` → `Activa tu cuenta para continuar.`, and `ACCOUNT_DISABLED` → `Tu cuenta no está disponible. Contacta al soporte.`; connection failures show `No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.` with a `Reintentar` button. The welcome view follows the provided `vistas/03-bienvenida-paciente` layout but displays the username returned by MS-Auth instead of a display name, which the endpoint does not provide.

| Script | Purpose |
|---|---|
| `npm run dev` | Start the Vite dev server on port 5173 |
| `npm run build` | Type-check and produce `dist/` |
| `npm run preview` | Serve the production build |
| `npm test` | Run Vitest and Testing Library tests |
| `npm run typecheck` | Run TypeScript without emitting files |

### Browser E2E flow (Playwright)

The Web and Desktop Playwright tests live in `tests/e2e` (`tests/e2e/web` covers registration, sign-in, cookie attributes, private access, sign-out and the patient profile). See [`tests/e2e/README.md`](tests/e2e/README.md) to run them in the container or on the host.

### Containerized frontend

`clients/web/Dockerfile` builds the Vite app in `node:24-alpine` and copies `dist/` into `nginx:1.27-alpine`. Ensure the repository-root `.env` is configured, then start the whole stack with:

```bash
docker compose up --build -d
docker compose ps
```

For a clean-slate verification, run `docker compose down -v` first. The `web` service is published at `http://localhost:4173` (`WEB_PORT=4173` in `.env`); `ms-auth` stays on `8080` and PostgreSQL on `DB_PORT`. All three services should report healthy.

Nginx serves the SPA and proxies `/api/patients` to MS-Patients and the other `/api/` requests to MS-Auth. Vite and Nginx preserve `Set-Cookie` and `Cookie`. In QA, API Gateway serves the frontend over HTTPS through the internal ALB; Nginx is the ALB default target, while the API-specific ALB rules continue forwarding to their private services.

Verification commands:

```bash
curl -sS -o /dev/null -w "%{http_code}\n" http://localhost:4173/
curl -sS -o /dev/null -w "%{http_code}\n" http://localhost:4173/bienvenida
docker compose logs web --tail 50
```

Both URLs return `200`; `/bienvenida` returns the SPA shell and the browser redirects to sign-in without a session. To run the browser flow through the container instead of the Vite dev server:

```bash
E2E_BASE_URL=http://localhost:4173 npm run test:web --workspace foraf-date-e2e
```

On PowerShell use `$env:E2E_BASE_URL='http://localhost:4173'; npm run test:web --workspace foraf-date-e2e`. With `E2E_BASE_URL` set, Playwright does not start the Vite dev server.

All SPA routes (`/`, `/iniciar-sesion`, `/registro`, `/bienvenida` and unknown paths) return `200` with the same `index.html`; redirects are applied client-side and Chromium reports no console errors.

### Mobile clients

The React client is also installable as a PWA: `clients/web/public/manifest.webmanifest`, the icons in `clients/web/public/icons/` and `clients/web/public/sw.js` enable `Install app` on Chrome Android and `Add to Home Screen` on Safari iOS. The service worker precaches the app shell and excludes the configured base path's `/api/` routes from caching.

Use the same origin for the PWA and both API paths. In QA, open `frontend_site_url` from Terraform. It provides HTTPS and supports the service worker. Use the API Gateway URL for native packages.

The Capacitor app in `clients/android/` bundles the Web/PWA assets. With bundled assets, the Android emulator defaults to Auth at `http://10.0.2.2:8080` and Patients at `http://10.0.2.2:8081`. When the app loads the web from a server (`CAPACITOR_SERVER_URL`, as on a physical device), it sends the API requests to that same server. The QA APK loads the web app from the HTTPS API Gateway URL, so every service and live update comes from that origin; it does not open while the QA web is down. Capacitor HTTP uses the Android cookie store.

Run these from `clients/android`:

| Script | Purpose |
|---|---|
| `npm run build:web` | Type-check and build the SPA consumed by the wrapper |
| `npm run cap:sync` | Build the SPA and sync the Capacitor Android project |
| `npm run cap:run` | Sync and launch the Capacitor Android project |

### One-command APK QR launcher

From PowerShell in the repository root, with Docker, JDK 21, Android SDK 36 and port 8000 available:

```powershell
.\scripts\start-mobile.ps1
```

The script detects the LAN IPv4, starts Compose with the `patients` profile (to book from the phone, start the four profiles first and add `-NoCompose`), and reads the published Web port to set `CAPACITOR_SERVER_URL`. It syncs Capacitor, builds `app-debug.apk`, serves it on port `8000`, generates the QR at `artifacts/app-qr.png` and opens it. If that port already serves the APK, the script reuses it. If another service occupies the port, specify a different one with `-ApkPort`. Keep the Android phone on the same Wi-Fi, scan the QR to download the APK, and allow installation from unknown sources. Stop the local stack with `docker compose --profile patients down`. Stop the APK server with `Stop-Process -Id <PID>` where `<PID>` comes from `Get-NetTCPConnection -LocalPort 8000 -State Listen`.

From the phone, never use `http://localhost:...`: `localhost` is the phone itself, not the PC running Compose. Use the LAN IP printed by the script or an HTTPS domain instead. `10.0.2.2` only applies to the Android emulator. The generated `artifacts/` directory is ignored by Git, so `app-qr.png` is not committed.

If the emulator cannot reach `10.0.2.2`, run `adb reverse tcp:4173 tcp:4173` and set `CAPACITOR_SERVER_URL=http://127.0.0.1:4173` before syncing and running the Android app. Replace `4173` with the published Compose Web port if you changed it. This route uses the active ADB session.

To build the APK against a hosted web URL instead of the local one:

```powershell
.\scripts\start-mobile.ps1 -AppUrl https://app.tudominio.com
```

To generate a QR for the publicly reachable APK, pass its S3 download URL after the download has been published:

```powershell
$apkUrl = terraform -chdir=terraform/environments/qa output -raw frontend_android_download_url
.\scripts\start-mobile.ps1 -ApkUrl $apkUrl -NoOpen
```

With `-ApkUrl`, no Docker, Gradle or local APK server is used. Use `-NoCompose` when the web stack is already running, `-NoOpen` to only generate the QR image, and `-ApkPort` to change the local APK download port. The debug APK is for QA; Play Store distribution requires a signed release AAB.

## Electron Desktop Client

`clients/desktop/` is an Electron + Vite + React + TypeScript desktop client designed for internal FORAF-DATE staff (administrators, receptionists, and ophthalmologists) on clinical workstations. Node 20.19+ and npm are required. The renderer follows the same source layout as the Web (see [`clients/README.md`](clients/README.md)), with unit tests in `tests/`. `electron/` contains the main process, `shared/` the contract of the preload bridge, and the renderer uses `HashRouter` for `file://` packaging.

### Startup instructions

1. Install dependencies once from the repository root:

```bash
npm ci
```

2. Launch the desktop application:

```bash
npm start --workspace foraf-date-desktop
```

### Windows installer

On Windows, build the x64 installer (`.exe`) with:

```powershell
npm run build:installer --workspace foraf-date-desktop
```

The installer is written to `clients/desktop/release/` as `FORAF-DATE-Desktop-Setup-<version>-x64.exe`. It uses NSIS and does not invoke WiX. The installer is currently unsigned, so Windows may show an unknown-publisher warning. The QA apply uploads it to the public S3 bucket; read the URL with `terraform -chdir=terraform/environments/qa output -raw frontend_desktop_download_url`. If the version changes, update the default `desktop_installer_path` in `terraform/environments/qa/main.tf`.

From the repository root, confirm the installer exists and open it with:

```powershell
Get-Item '.\clients\desktop\release\FORAF-DATE-Desktop-Setup-1.0.0-x64.exe'
Start-Process '.\clients\desktop\release\FORAF-DATE-Desktop-Setup-1.0.0-x64.exe'
```

If the version changes, use the matching version in the filename.

For live development with hot-module replacement (HMR), start the Vite dev server and then run the Electron launcher:

```bash
# Terminal 1: Start renderer dev server
npm run dev --workspace foraf-date-desktop

# Terminal 2: Launch Electron pointing to dev server
VITE_DEV_SERVER_URL=http://localhost:5174 npm run electron:start --workspace foraf-date-desktop
```

In PowerShell, set `$env:VITE_DEV_SERVER_URL = 'http://localhost:5174'` before running `npm run electron:start --workspace foraf-date-desktop`.

### Environment configuration

The client reads environment configuration through `VITE_API_BASE_URL`.
- Default: `http://localhost:8080/api/auth` (or `/api/auth` under dev server proxy).
- By environment: set `VITE_API_BASE_URL` in root `.env` or in `clients/desktop` to point to any institutional MS-Auth deployment (e.g. `http://localhost:8080/api/auth` or `https://api.forafdate.org/api/auth`).
- Relative paths are automatically resolved to `http://localhost:8080/api/auth` when packaged under the Electron `file://` protocol.
- `VITE_CATALOG_API_BASE_URL` points to MS-Service-Catalog (default `http://localhost:8083/api/v1`). The build writes it to `dist/catalog-api.json`; under the Vite dev server `/api/v1/services`, `/api/v1/specialties` and `/api/v1/catalog` are proxied to port `8083`.
- `VITE_APPOINTMENTS_API_BASE_URL` points to MS-Appointments (default `http://localhost:8084/api/v1/appointments`).
- `VITE_MEDP_API_BASE_URL` points to MS-MedicalProfessionals (default `http://localhost:8082/api/v1/medical-professionals`). The build writes it to `dist/medp-api.json`; under the Vite dev server `/api/v1/medical-professionals` is proxied to port `8082`.

### Signed-in shell and API access

Every signed-in page (`/panel`, `/gestion-de-citas`, `/agenda`, `/catalogo`, `/precio`, `/reglas-de-citas`, `/especialistas`, `/personal`, `/perfil`) renders inside `AppShell`: a full-width layout with a sidebar whose entries depend on the role (`src/utils/roles.ts`), a top bar with the account and `Cerrar sesión`, and the page content. `StaffLayout` loads the session once (`GET /api/auth/staff/me`) and shares it with the pages through `useStaffSession()`; without a session it redirects to `/iniciar-sesion`.

Calls to other microservices go through the Electron main process, like the staff sign-in, so the session cookie never reaches the renderer. `electron/apiRoutes.ts` lists the only calls the renderer may make to each service (`auth`, `catalog`, `medp` and `appointments`); the main process also checks the sender, requires HTTPS outside `localhost`, and times out after 15 seconds. In the browser (Vite dev server) the same client falls back to `fetch` with the cookie. `src/services/apiClient.ts` turns the `ProblemDetail` error bodies of the services into `ApiProblemError`, and `src/utils/apiErrors.ts` maps `400`, `401`, `403`, `404`, `409`, `503`, and connection failures to Spanish messages (a `401` sends the user back to sign in). To expose another microservice, add it to `ApiService`, its allow-list, and its base URL in `main.ts` and `vite.config.ts`.

### Catalog and standard price (`/catalogo`, `/precio`)

The foundation charges one price for every service, so the screens separate who does what. Roles other than `ADMINISTRATOR` and `RECEPTIONIST` see `No tienes acceso a esta sección.` and the pages make no API calls.

- **Catalog (`/catalogo`):** lists services (search by code or name ignoring accents, specialty filter, loading, empty, and error states with `Reintentar`) and shows a detail panel that can be closed. The screen is labelled `Servicios`. There is no edit or create action: the initial services come from a catalog migration. `ADMINISTRATOR` also sees inactive services with the `Estado` filter and column, activates or deactivates them after a confirmation, and sees the available ophthalmologists in the panel (`GET /api/v1/services/{id}/specialists`, which answers `503` when the specialist directory is down). `RECEPTIONIST` gets the same list and detail read-only (the panel only offers `Cerrar`): no `Activar`/`Desactivar`, no `Estado`, and no ophthalmologists list (its role cannot call that endpoint); the API only returns active services to that role.
- **Price (`/precio`):** `ADMINISTRATOR` and `RECEPTIONIST` read the standard price (`GET /api/v1/catalog/price`) and change it (`PUT`, from `0` to `99999999.99` with up to 2 decimals); every service shows the new value. The price is never edited per service. The open screen follows the price stream, so a change made on another computer shows its new value and date without reloading.

Every successful change replaces the row locally, so the list never shows stale data.

### Specialists (`/especialistas`, `/perfil`)

The two screens split by role and talk to MS-MedicalProfessionals (`medp` in `electron/apiRoutes.ts`: `GET /specialists`, `GET /specialists/me`, `POST /specialists`, `PUT /specialists/{id}`, `PATCH /specialists/{id}/status`). Other roles see `No tienes acceso a esta sección.` and the pages make no API calls.

- **Directory (`/especialistas`, `ADMINISTRATOR`):** lists every profile the ophthalmologists registered (search by name or license ignoring accents, specialty and status filters) and activates or deactivates them after a confirmation. The administrator does not create or edit profiles: registering needs the ophthalmologist's account id, so each ophthalmologist fills in their own.
- **Profile (`/perfil`, `OPHTHALMOLOGIST`):** the sidebar of an ophthalmologist shows `Inicio`, `Mi agenda` and `Perfil`. The form loads their own profile with `GET /specialists/me` (a `404` just means it was not registered yet), registers it the first time; once saved, the profile is shown read-only with an `Editar perfil` button at the right of the title (the form comes back on demand and `Cancelar` restores what was saved): full name, license number and the specialties, which come from the catalog list (`GET /specialties`); the form has no email field and an edit sends back the one already stored. The form uses two columns (data on the left, specialties on the right) and leaves room for the weekly schedule (`MEDP-FE-01-02`). A duplicate license (`409`) is shown next to its field. They never see another specialist.

Under the saved profile, `Perfil` also holds two sections (calls through `medp`: `GET`/`PUT /specialists/{id}/schedules`, `GET`/`POST /specialists/{id}/blocks`, `DELETE /specialists/{id}/blocks/{blockId}`):

- **Weekly schedule:** every specialist attends Monday to Friday within the clinic hours (08:00 to 15:00 by default), which the administrator changes in `Reglas de citas`. The section shows the week, and `Editar horario` only activates or deactivates days; appointments already booked on a deactivated day are flagged for rescheduling.
- **Blocks:** a table with the `Estado` filter (`Activos` by default, `Liberados`, `Todos`), `Nuevo bloqueo` (type: surgery, absence, training or other; start and end as local date and time within the attention hours, sent as UTC; optional reason up to 300 characters; `409` when it crosses an active block) and `Liberar` after a confirmation, which keeps the block in the history as released.

Both sections update live: while `Perfil` is open, the Electron main process keeps `GET /specialists/availability-stream?specialistId={id}` (Server-Sent Events) open with the session cookie and tells the screen to reload them on each `agenda-update`. An edit in progress is never overwritten; the form only warns that the schedule changed elsewhere. A dropped or silent (60 s) stream reconnects with a growing delay (1 s to 30 s) and reloads, a `401`/`403` stops it, and leaving `Perfil` closes it. The browser development mode (`npm run dev` without Electron) has no live updates.

The administrator's directory (`/especialistas`) follows the same stream without a `specialistId` and reloads the list when a specialist is registered, edited, activated or deactivated, keeping the search and filters. MS-MedicalProfessionals announces those changes as `SPECIALIST_REGISTERED`, `SPECIALIST_UPDATED` and `SPECIALIST_STATUS_CHANGED` events.

The `Perfil` of the ophthalmologist also reloads the saved profile on those events, so the deactivated notice appears or disappears as soon as an administrator changes the status. While the profile is deactivated, the `Editar perfil`, `Editar horario`, `Nuevo bloqueo` and `Liberar` actions are hidden and any open editor or dialog closes; everything stays readable.

The administrator does not manage these sections from the directory yet.

Run `npm run typecheck --workspace foraf-date-desktop` and `npm run test:unit --workspace foraf-date-desktop` to verify; the tests mock `fetch` and the Electron bridge, so no service has to run.

### Staff authentication flow & role-based home screens

Internal staff accounts authenticate against `POST /api/auth/staff/login`. The sign-in screen displays the `Acceso del personal` card alongside the `Acceso por rol` reference panel (`Administración`, `Recepción`, `Especialista`). Once signed in, the client displays the dedicated role screen:

| Account Role | Username Variable | Local Default | Password Variable | Role Home Screen | Role Label |
|---|---|---|---|---|---|
| Administrator | `AUTH_SEED_ADMIN_USERNAME` | `admin.test` | `AUTH_SEED_ADMIN_PASSWORD` | `Administración` | `ROL · Administrador` |
| Receptionist | `AUTH_SEED_RECEPTIONIST_USERNAME` | `receptionist.test` | `AUTH_SEED_RECEPTIONIST_PASSWORD` | `Recepción` | `ROL · Recepcionista` |
| Ophthalmologist | `AUTH_SEED_OPHTHALMOLOGIST_USERNAME` | `ophthalmologist.test` | `AUTH_SEED_OPHTHALMOLOGIST_PASSWORD` | `Especialista` | `ROL · Oftalmólogo` |
| Ophthalmologist | `AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME` | `ophthalmologist2.test` | `AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD` | `Especialista` | `ROL · Oftalmólogo` |

Staff accounts have no personal name: the Desktop identifies the signed-in user by role only.

### Handled scenarios & error states

- **Successful Sign-In**: MS-Auth returns `{ id, username, role }` and sets the session cookie. `id` is the account id, the same value carried as the JWT subject, which other services (for example MS-MedicalProfessionals through `authUserId`) use to link a record to the account; no credential data is returned. The panel calls `GET /api/auth/staff/me` to load the role and identity.
- **Role Home Screen**: Displays `Sesión de personal activa.` and `ROL · <Rol>`.
- **Invalid Credentials (`INVALID_CREDENTIALS` 422)**: Displays `El usuario o la contraseña no son correctos.` and retains the user on the sign-in screen without establishing a session.
- **Pending Activation (`ACCOUNT_INACTIVE` 403)**: Displays `Activa tu cuenta para continuar.`
- **Disabled Account or Patient Account on Desktop (`ACCOUNT_TYPE_FORBIDDEN` / `ACCOUNT_DISABLED` 403)**: Displays `Esta cuenta no está habilitada para acceder al escritorio.`
- **Connection Failures**: Network/fetch errors display `No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.` with an inline `Reintentar` action that retains the already-entered username.
- **Client-side Validation**: Blank username or password fields trigger immediate field errors (`Ingresa tu usuario.`, `Ingresa tu contraseña.`) without sending redundant network requests.

### Sign-out & workstation account switching

- Clicking `Cerrar sesión` sends credentialed `POST /api/auth/logout` and returns to sign-in after the session is invalidated.
- Only a successful `2xx` response revokes the session in MS-Auth, clears the local storage session, and redirects to `/iniciar-sesion`.
- If the revocation request fails, the local session is preserved and `No pudimos cerrar la sesión. Inténtalo de nuevo.` is displayed.
- Opening `/panel` without an active session redirects to `/iniciar-sesion`. The packaged Electron app uses its Chromium cookie store through the main process.
- On shared clinical workstations, after signing out, a second staff member can immediately sign in with their own credentials and see their respective role home screen and account identity.

| Script | Purpose |
|---|---|
| `npm start` | Type-check, compile renderer and main process, and launch Electron |
| `npm run dev` | Start the Vite renderer dev server on port 5174 |
| `npm run electron:start` | Launch Electron runtime |
| `npm run build` | Build production renderer bundle (`dist/`) and Electron main process (`dist-electron/`) |
| `npm run build:installer` | Build the Windows x64 NSIS installer in `release/` |
| `npm test` | Run Vitest and Testing Library test suite |
| `npm run typecheck` | Run TypeScript type checks across renderer and Electron process |

## Root pom.xml

The root `pom.xml` is the aggregator POM for the microservices monorepo. It uses `<packaging>pom</packaging>` with coordinates `org.forafdate:foraf-date-parent:1.0.0-SNAPSHOT`, inherits Spring Boot `3.5.16`, and sets Java 21 for every module.

Each microservice has its own Maven Wrapper. For `ms-auth`:

```bash
cd services/ms-auth
./mvnw compile
```

On Windows use `mvnw.cmd compile`. The root `pom.xml` remains the monorepo aggregator for builds with Maven installed.

Its modules are `ms-auth`, `ms-patients`, `ms-medical-professionals`, `ms-service-catalog`, `ms-appointments`, `ms-payments` and `ms-medical-records`.

## MS-Auth: Docker Compose, PostgreSQL, Flyway, and Health Check

The Spring MVC code is organized into `controller`, `dto`, `service`, `model`, and `repository` packages. Flyway creates `public.users` and `public.auth_sessions` in the separate `ms_auth` database.

### Prerequisites

- Docker Desktop / Docker Compose
- Port `5434` available for PostgreSQL (or adjust `DB_PORT` in `.env`)
- Port `8080` available for MS-Auth
- Port `4173` available for the web frontend (or adjust `WEB_PORT` in `.env`)

### Setup

1. Configure the repository-root `.env` with the local database, JWT signing keys, and application settings. Docker Compose reads `.env` at startup. Keep credentials and private keys in this ignored file; `.env.example` is not loaded by local Compose or the QA workflow.

2. Build and start PostgreSQL, MS-Auth and the web frontend from the repository root:

```bash
docker compose up --build -d
```

This builds `services/ms-auth/Dockerfile` and `clients/web/Dockerfile`, starts the dedicated database `ms_auth`, applies Flyway migrations on MS-Auth startup, creates the volume `ms_auth_pgdata`, publishes PostgreSQL on `DB_PORT` from `.env`, publishes MS-Auth on port `8080`, and publishes the Nginx-served React app on `WEB_PORT` from `.env` (`4173` in the provided example).

3. Check container status:

```bash
docker compose ps
```

`ms-auth-db`, `ms-auth` and `web` should be up, with their healthchecks reported as healthy.

4. For a local Maven or JAR run, set `AUTH_JWT_PRIVATE_KEY_B64` and `AUTH_JWT_PUBLIC_KEY_B64` in the launch terminal using the values from `.env`. Export `AUTH_JWT_ISSUER`, `AUTH_JWT_AUDIENCE` and `AUTH_JWT_KEY_ID` there if you changed the defaults. Then start PostgreSQL and set its connection variables. For example, in Bash:

```bash
export DB_HOST=localhost DB_PORT=5434 DB_NAME=ms_auth DB_USER=ms_auth_user DB_PASSWORD=ms_auth_pass
docker compose up -d --wait ms-auth-db
cd services/ms-auth
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
$env:DB_HOST = 'localhost'
$env:DB_PORT = '5434'
$env:DB_NAME = 'ms_auth'
$env:DB_USER = 'ms_auth_user'
$env:DB_PASSWORD = 'ms_auth_pass'
docker compose up -d --wait ms-auth-db
Set-Location services/ms-auth
.\mvnw.cmd spring-boot:run
```

Spring reads those variables at startup. With the service running, check `http://localhost:8080/actuator/health` for HTTP 200 and PostgreSQL status `UP`.

### JWT signing keys (RS256)

MS-Auth signs bearer JWTs with RS256 and requires both keys at startup. From the repository root, run the PowerShell script with OpenSSL installed. On Windows it can also use the OpenSSL bundled with Git for Windows.

```powershell
# Create .env from the example if you do not already have one.
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
.\scripts\generate-jwt-keys.ps1 -UpdateEnv
```

If Windows PowerShell blocks script execution, run `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\generate-jwt-keys.ps1 -UpdateEnv` to apply the execution policy only to that process.

The script generates a 2048-bit RSA key pair and writes these single-line Base64-encoded PEM values. Run it without `-UpdateEnv` to print the assignments for manual setup. Running it again generates a new pair, so previously issued JWTs will fail signature verification after the services reload the keys.

```dotenv
AUTH_JWT_ISSUER=ms-auth
AUTH_JWT_AUDIENCE=foraf-date
AUTH_JWT_KEY_ID=primary
AUTH_JWT_PRIVATE_KEY_B64=<base64 PKCS#8 private key>
AUTH_JWT_PUBLIC_KEY_B64=<base64 X.509 public key>
PATIENTS_JWT_PUBLIC_KEY_B64=<same public key>
```

Commit only the empty key placeholders in `.env.example`. Compose shares the issuer, audience and key ID between the services. MS-Patients receives only the public key and falls back to `AUTH_JWT_PUBLIC_KEY_B64` when its own variable is empty. The script updates the three key values; issuer, audience and key ID come from `.env` or the shown Compose defaults.

### Flyway Verification

- With an empty database, Flyway applies `V1__init_auth_schema.sql`, `V2__drop_staff_display_name.sql` and `V3__staff_authenticate_against_directory.sql` and registers them in `flyway_schema_history`.
- When restarting the service with the same Docker volume, Flyway detects the applied migrations and startup continues normally.
- The configuration uses `spring.jpa.hibernate.ddl-auto=validate`; Hibernate does not create or modify the schema.

### Database access

To inspect the local database from inside the container, `POSTGRES_USER` and `POSTGRES_DB` are already available as environment variables there:

```bash
docker compose exec -it ms-auth-db sh
psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"
```

Useful queries:

```sql
SELECT id, username, role, status, created_at FROM users;
SELECT u.username, s.expires_at, s.revoked_at FROM auth_sessions s JOIN users u ON u.id = s.user_id;
```

Leave `psql` with `\q` and the container shell with `exit`.

### Health check (Actuator)

With PostgreSQL and MS-Auth running, verify the service status:

```bash
curl http://localhost:8080/actuator/health
```

Expected response with database available (HTTP 200):

```json
{
  "status": "UP",
  "components": {
    "db": {
      "status": "UP",
      "details": {
        "database": "PostgreSQL",
        "validationQuery": "isValid()"
      }
    },
    "diskSpace": {
      "status": "UP"
    },
    "ping": {
      "status": "UP"
    },
    "ssl": {
      "status": "UP"
    }
  }
}
```

If PostgreSQL stops while MS-Auth is still running, the endpoint reports the database as unavailable. The `db` indicator changes to `DOWN` and the health check responds with status `DOWN` (HTTP 503):

```bash
docker compose stop ms-auth-db
curl http://localhost:8080/actuator/health
```

Expected response:

```json
{
  "status": "DOWN",
  "components": {
    "db": {
      "status": "DOWN",
      "details": {
        "error": "org.springframework.jdbc.CannotGetJdbcConnectionException: ..."
      }
    }
  }
}
```

To restore the service, start PostgreSQL again:

```bash
docker compose start ms-auth-db
```

### Docker Compose verification

From the repository root:

```bash
docker compose down -v
docker compose up --build -d
docker compose ps
docker compose logs ms-auth
curl -i http://localhost:8080/actuator/health
```

After Flyway applies the migrations, health returns `200 OK` with `"status":"UP"`. Then exercise the patient API with a unique username:

```bash
curl -i -X POST http://localhost:8080/api/auth/patients/registration \
  -H "Content-Type: application/json" \
  -d '{"username":"docker.test","password":"Example password 42","passwordConfirmation":"Example password 42"}'

curl -i -X POST http://localhost:8080/api/auth/patients/login -c foraf.cookies -H "X-Session-Request: 1" \
  -H "Content-Type: application/json" \
  -d '{"username":"docker.test","password":"Example password 42"}'

curl -i http://localhost:8080/api/auth/patients/me \
  -b foraf.cookies -H "X-Session-Request: 1"

curl -i -X POST http://localhost:8080/api/auth/logout -c foraf.cookies \
  -b foraf.cookies -H "X-Session-Request: 1"

curl -i http://localhost:8080/api/auth/patients/me \
  -b foraf.cookies -H "X-Session-Request: 1"
```

Expected statuses: `201`, `200`, `200`, `204`, and `401 SESSION_INVALID` for the final protected request.

### Patient Registration

With PostgreSQL and MS-Auth running, register a patient:

```bash
curl -i -X POST http://localhost:8080/api/auth/patients/registration \
  -H "Content-Type: application/json" \
  -d '{"username":"ana.vera","password":"Example password 42","passwordConfirmation":"Example password 42"}'
```

`201 Created`:

```json
{"username":"ana.vera"}
```

The backend assigns `PATIENT` and `ACTIVE`, stores a BCrypt hash in `users.password_hash` and discards `passwordConfirmation`. PostgreSQL enforces username uniqueness, so concurrent requests for the same username create only one account.

Field errors use `code` and `field`:

```json
{"code":"USERNAME_TAKEN","field":"username"}
```

| Status | code | field |
|---|---|---|
| 400 | `REQUIRED` | `username`, `password` or `passwordConfirmation` |
| 400 | `USERNAME_LENGTH` | `username` |
| 400 | `PASSWORD_LENGTH` | `password` |
| 400 | `PASSWORD_MISMATCH` | `passwordConfirmation` |
| 409 | `USERNAME_TAKEN` | `username` |
| 400 | `MALFORMED_REQUEST` | omitted |

### Patient Sign-In

Sign in with an active patient account:

```bash
curl -i -X POST http://localhost:8080/api/auth/patients/login -c foraf.cookies -H "X-Session-Request: 1" \
  -H "Content-Type: application/json" \
  -d '{"username":"ana.vera","password":"Example password 42"}'
```

`200 OK`:

```json
{"username":"ana.vera"}
```

Login sets the RS256 JWT in the `foraf_session` cookie. The `kid` identifies the signing key and `jti` identifies the session. Auth stores only the SHA-256 token hash and checks the session row. Sessions expire after 24 hours by default.

Protected request:

```bash
curl -i http://localhost:8080/api/auth/patients/me \
  -b foraf.cookies -H "X-Session-Request: 1"
```

`200 OK`:

```json
{"username":"ana.vera"}
```

| Status | code | field |
|---|---|---|
| 400 | `REQUIRED` | `username` or `password` |
| 400 | `MALFORMED_REQUEST` | omitted |
| 422 | `INVALID_CREDENTIALS` | omitted |
| 403 | `ACCOUNT_INACTIVE` | omitted |
| 403 | `ACCOUNT_DISABLED` | omitted |
| 403 | `ACCOUNT_TYPE_FORBIDDEN` | omitted |
| 401 | `SESSION_REQUIRED` | omitted |
| 401 | `SESSION_INVALID` | omitted |
| 401 | `SESSION_EXPIRED` | omitted |

### Staff Sign-In

Internal staff accounts are created outside this endpoint; locally you can use the optional seed described below. Sign in from Electron with an active account:

```bash
curl -i -X POST http://localhost:8080/api/auth/staff/login -c foraf.cookies -H "X-Session-Request: 1" \
  -H "Content-Type: application/json" \
  -d '{"username":"receptionist.test","password":"<local-password>"}'
```

`200 OK`:

```json
{"id":"7c9e6679-7425-40de-944b-e07fc1f90ae7","username":"receptionist.test","role":"RECEPTIONIST"}
```

`id` is the account id and always equals the `sub` claim of the issued JWT. `GET /api/auth/staff/me` (session cookie or `Authorization: Bearer`) returns the same body for the current staff session, `401` without one.

Supported roles are `ADMINISTRATOR`, `RECEPTIONIST` and `OPHTHALMOLOGIST`. A patient account using this route receives `403 ACCOUNT_TYPE_FORBIDDEN`. Reuse `POST /api/auth/logout` with the session cookie to revoke the session.

| Status | code | field |
|---|---|---|
| 400 | `REQUIRED` | `username` or `password` |
| 400 | `MALFORMED_REQUEST` | omitted |
| 422 | `INVALID_CREDENTIALS` | omitted |
| 403 | `ACCOUNT_INACTIVE` | omitted |
| 403 | `ACCOUNT_DISABLED` | omitted |
| 403 | `ACCOUNT_TYPE_FORBIDDEN` | omitted |

### Staff Directory

Internal staff sign in with their Active Directory account. `ms-auth` binds to the directory as the person who signs in, reads their groups (`FORAF-Administrators`, `FORAF-Receptionists` or `FORAF-Specialists`) and maps them to the role. It stores no staff password: the `users` row only links the username to a stable account id. Terraform passes the directory addresses in `AUTH_LDAP_URLS`; without them (directory turned off) staff sign-in answers `503 DIRECTORY_UNAVAILABLE`.

`docker compose` starts `ms-auth-ldap`, a small OpenLDAP server (`services/ms-auth/ldap/`) that stands in for the directory, so local development and the CI test the real LDAP path. It creates the four accounts from the same variables that deployed environments read from GitHub secrets:

```properties
AUTH_SEED_ADMIN_USERNAME=admin.test
AUTH_SEED_ADMIN_PASSWORD=<local-password>
AUTH_SEED_RECEPTIONIST_USERNAME=receptionist.test
AUTH_SEED_RECEPTIONIST_PASSWORD=<local-password>
AUTH_SEED_OPHTHALMOLOGIST_USERNAME=ophthalmologist.test
AUTH_SEED_OPHTHALMOLOGIST_PASSWORD=<local-password>
AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME=ophthalmologist2.test
AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD=<local-password>
```

An account without a password is not created. How the directory is built in QA, how staff accounts are managed and what to do when sign-in fails is in [docs/directory.md](docs/directory.md). The default usernames and their roles:

| Default username | role |
|---|---|
| `admin.test` | `ADMINISTRATOR` |
| `receptionist.test` | `RECEPTIONIST` |
| `ophthalmologist.test` | `OPHTHALMOLOGIST` |
| `ophthalmologist2.test` | `OPHTHALMOLOGIST` |

#### Enabling and disabling staff accounts

An administrator enables and disables the accounts of the receptionist and the specialists from the `Personal` screen of the desktop application. The state lives only in the directory (the `userAccountControl` flag of the account): `ms-auth` keeps no copy and no service account. Each call carries the administrator's own password, which `ms-auth` uses to bind to the directory for that single operation, so the directory permission of `FORAF-Administrators` decides who may change an account. The administrator is never listed and cannot be disabled.

| Endpoint | Purpose |
|---|---|
| `POST /api/auth/staff/accounts/list` | Lists the receptionist and specialist accounts with their role and state. |
| `POST /api/auth/staff/accounts/{username}/disable` | Disables the account and closes all its open sessions. |
| `POST /api/auth/staff/accounts/{username}/enable` | Enables the account again. |

All three take `{ "password": "<administrator password>" }`, need the session cookie and the `X-Session-Request: 1` header, and answer `403 ROLE_FORBIDDEN` to anyone who is not an administrator, `422 INVALID_CREDENTIALS` (field `password`) for a wrong password, `404 STAFF_NOT_FOUND` for an account outside the receptionist and specialist groups, `403 STAFF_PROTECTED` for the administrator, `403 DIRECTORY_PERMISSION_DENIED` when the directory refuses the change and `503 DIRECTORY_UNAVAILABLE`. A token that was already issued stays valid for the other microservices until it expires, because they validate it with the public key only.

#### Signing out a disabled staff member in real time

`GET /api/auth/staff/session/stream` is a server-sent events stream for the signed-in staff member (session cookie or Bearer token; `401` without a valid staff session). `ms-auth` re-reads that session from the database every `auth.session.stream.check-interval` (5 seconds by default, env `AUTH_SESSION_STREAM_CHECK_INTERVAL`), so it works with several tasks and keeps nothing in shared memory. When the session stops being valid (an administrator disabled the account, it was revoked or it expired) it sends one `session-ended` event with no data and closes. A connection lives at most `auth.session.stream.timeout-seconds` (600) and sends a heartbeat every 25 seconds; it carries no credentials, only the session state.

The desktop application opens the stream after the layout loads the session and closes it on sign-out. On the event, and again after every reconnection, it checks `GET /api/auth/staff/me`; if the session is gone it signs out locally and returns to the sign-in screen with a Spanish notice. A disabled person is therefore taken out within a few seconds, without reloading. Other microservices still accept an issued token until it expires.

#### Closing sessions when the directory changes

A change made directly in the directory (an account disabled or deleted, or a member removed from a role group) closes the staff member's sessions too. In QA the directory security log reaches `ms-auth` through a notice function (`POST /internal/directory-notices`, not exposed through the API Gateway and protected by `AUTH_INTERNAL_SHARED_SECRET`), and `ms-auth` also checks the directory (disabled, deleted or out of every role group) with the read-only account (`AUTH_LDAP_SERVICE_USERNAME`, `AUTH_LDAP_SERVICE_PASSWORD`) 30 seconds after it starts and then every `AUTH_DIRECTORY_AUDIT_INTERVAL` (default `6h`). Locally set the three variables in `.env` (empty turns the endpoint and the check off) and send the same notice by hand. The design and the events are in [docs/directory.md](docs/directory.md#changes-made-directly-in-the-directory). When the directory cannot answer, the check is retried every `AUTH_DIRECTORY_AUDIT_RETRY_INTERVAL` (5 minutes by default) until one finishes.

### Sign-Out

Revoke the active session using the cookie jar:

```bash
curl -i -X POST http://localhost:8080/api/auth/logout -c foraf.cookies \
  -b foraf.cookies -H "X-Session-Request: 1"
```

`204 No Content` with no response body. Logout sets `auth_sessions.revoked_at` for that session, and other valid sessions for the same user keep access. MS-Auth returns `401 SESSION_INVALID` when the revoked JWT is reused. MS-Patients checks the session with MS-Auth, so it rejects that JWT too.

| Status | code | field |
|---|---|---|
| 401 | `SESSION_REQUIRED` | omitted |
| 401 | `SESSION_INVALID` | omitted |
| 401 | `SESSION_EXPIRED` | omitted |

`POST /api/auth/logout` and `204 No Content` are implemented for FOR-67 and defined in AUTH-DOC-02 v0.8.

### MS-Auth login load test (k6)

k6 runs in the optional Docker Compose `load-test` profile and exercises the patient login, followed by the session check (`/api/auth/patients/me`) and the sign-out. The script prepares a fixed pool of patient accounts through registration before the measured load; later runs reuse those accounts. Registration and setup logins are not part of the login latency or error-rate thresholds. This profile does not start n8n or send email.

Set `AUTH_LOAD_PATIENT_PASSWORD` in the repository-root `.env` to a password of at least 15 characters, then run a short local test:

```powershell
docker compose --profile load-test run --rm ms-auth-k6
```

By default, the local run ramps to 5 virtual users per enabled login endpoint, holds for 10 seconds, and writes `artifacts/load-tests/ms-auth/summary.json`. The account count must be at least `AUTH_LOAD_MAX_VUS`. Existing patient test accounts are checked by logging in with the configured password; a mismatch fails setup instead of silently using the account.

To include staff login, prepare the local seeded staff account and set `AUTH_LOAD_INCLUDE_STAFF_LOGIN=true`, `AUTH_LOAD_STAFF_USERNAME`, and `AUTH_LOAD_STAFF_PASSWORD` in `.env`. Staff accounts are not created by the public patient registration endpoint. Local k6 settings are read from `.env`; do not pass them as command-line options.

`AUTH_LOAD_P95_THRESHOLD_MS` and `AUTH_LOAD_ERROR_RATE_THRESHOLD` configure the load-test gates; the sample defaults (1000 ms p95 and 1% failures) are starting values, not a capacity guarantee. Set thresholds to the agreed service objective before relying on the result as a promotion gate.


### Session cookies in local and QA

- **Local:** copy `.env.example` to `.env`. Keep `AUTH_COOKIE_SECURE=false` for HTTP development and use the same host name for both APIs. Compose sets `PATIENTS_AUTH_BASE_URL=http://ms-auth:8080`. When running the JVMs directly, the default is `http://localhost:8080`.
- **QA deployment:** the current web, mobile (APK) and desktop links are in the `QA` environment variables `QA_WEB_URL`, `QA_APK_URL` and `QA_DESKTOP_URL`. Auth uses `Secure` cookies. The web uses the API Gateway stage origin for both API paths. Android and Electron use the HTTPS gateway URL and their native cookie stores. Keep any credentialed browser CORS origins explicit. Patients confirms each session through `GET /api/auth/patients/me` over the private network (`PATIENTS_AUTH_BASE_URL`).
- **Contract:** login returns identity data and sets a host-only `HttpOnly` cookie. The cookie path is `/` so it also works when the QA gateway adds its stage prefix. `SameSite=Lax` is the default. Cookie-based writes and login require `X-Session-Request: 1`. The clients restore identity from `/me`; JavaScript storage holds no JWT.
- **Checks:** the promotion runs UT, FT, E2E and k6. After deployment, CI runs `terraform/environments/qa/scripts/ci/session_cookies.py` against the HTTPS site, verifying access to both APIs, cookie clearing and HTTP 401 on replay. To reproduce over a running local Vite proxy, run `python terraform/environments/qa/scripts/ci/session_cookies.py http://localhost:5173`. Validate login, reopen and logout in the packaged APK and Electron against QA.
- **Load tests:** k6 reads the login cookie and sends that cookie for each synthetic patient. The isolated load environment still uses the no-email sink.


### Communication and data model

MS-Auth exposes registration, sign-in and sign-out. It issues RS256 JWTs in HttpOnly cookies and persists their hashes, expiration and revocation timestamps. MS-Patients verifies the JWT signature and checks the active session in MS-Auth on each protected request.

| Table | Purpose | Key fields |
|---|---|---|
| `users` | Access account and role | `id`, `username` (unique, 4-30), `password_hash`, `role`, `status`, `created_at` |
| `auth_sessions` | JWT sessions with SHA-256 token hashes, expiration and revocation | `id`, `user_id` (FK), `token_hash` (SHA-256, unique), `created_at`, `expires_at`, `revoked_at` |

Relationship: a `user` can have zero or many `auth_sessions`; each session belongs to a single user.
