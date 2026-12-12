# MS-MedicalProfessionals tests

How to run the three test layers of `services/ms-medical-professionals` locally and where they run in CI.

| Layer | Jira | Location | Local command | CI workflow |
| --- | --- | --- | --- | --- |
| Unit | `MEDP-TES-01` | `src/test/java/org/foraf/medp/unit` (`*UnitTest`) | `./mvnw -Dtest='*UnitTest' test` | `Backend UT` (`backend-unit.yml`) |
| Functional API | `MEDP-TES-02` | `src/test/java/org/foraf/medp/functional` (`*IntegrationTest`) | `./mvnw -Dtest='*IntegrationTest' test` | `Backend FT` (`backend-functional.yml`) |
| Load (k6) | `MEDP-TES-03` | `tests/load/ms-medical-professionals` | `docker compose ... run --rm ms-medp-k6` (see below) | `Backend LT` (`backend-load.yml`) and `Backend LT on QA` (`backend-load-qa.yml`) |

Run the Maven commands from `services/ms-medical-professionals`. Unit tests need no infrastructure. Functional tests need Docker running: they start the real service against throwaway PostgreSQL, Redis, and RabbitMQ Testcontainers and sign their own test JWTs.

## Unit tests

JUnit 5 and Mockito tests for the domain and application layers: specialist state rules, weekly schedule and block validation, role and ownership checks (`Caller`), the command and query handlers, and the available slots feature (`SlotCalculatorDomainService` with block subtraction, past slots and daylight-saving changes, `CatalogService` compatibility, and `AvailableSlotsQueryHandler` with its cache and failure paths). They start no HTTP server, Spring context, or external service.

## Functional API tests

`@SpringBootTest` with MockMvc. They cover specialists, weekly schedules, and schedule blocks: status codes and JSON bodies (`200`, `201`, `400`, `401`, `403`, `404`, `409`), RBAC and agenda ownership, duplicate licenses, overlapping blocks (including concurrent requests), cache eviction, and the RabbitMQ events. `AvailableSlotsApiIntegrationTest` covers `available-slots` against a local stand-in for MS-Service-Catalog (`CatalogStub`): exact slots, empty results (inactive specialist, unknown or incompatible service, past range), the `medp:slots:*` cache with its 10-minute TTL and its eviction on schedule, block, status, and specialty changes, `400`, `401`, `403`, `404`, and `503` (retried, timed out, circuit breaker, not cached), and the last known service data during a catalog outage.

## k6 load tests

`agenda-load.js` ramps up virtual users that each own an isolated specialist and repeat: directory query, weekly schedule replacement, two available slots queries (the first is cold because the schedule replacement evicted the cache and asks MS-Service-Catalog, the second is served from Redis), block creation, and block release. The slot queries run only when `MEDP_LOAD_CATALOG_BASE_URL` is set: `setup()` then creates a catalog service as the admin (specialty `MEDP_LOAD_CATALOG_SPECIALTY_ID`, default the seeded Retina) and gives the specialists that specialty too, and `teardown()` deactivates it. Thresholds (p95 latency and error rate) are configurable.

Tokens are not forged: `setup()` signs in the seeded `admin.test` and `ophthalmologist.test` accounts through MS-Auth and registers one specialist per virtual user with a unique license number. `teardown()` deactivates them, and every block is released, so a run leaves nothing active.

A specialty must already exist, because the service has no endpoint to create them. Pass its id as `MEDP_LOAD_SPECIALTY_ID`.

### Local run

1. In the repository-root `.env`, enable the MS-Auth seed (`AUTH_SEED_ENABLED=true` plus the `AUTH_SEED_*_PASSWORD` values, and the JWT keys described in the root `README.md`), then set `MEDP_LOAD_ADMIN_PASSWORD` and `MEDP_LOAD_OPHTHALMOLOGIST_PASSWORD` to the same passwords as the admin and ophthalmologist seed values.
2. Start the services and create the specialty (add `ms-service-catalog` and the `srvc` profile, and set `MEDP_LOAD_CATALOG_BASE_URL=http://ms-service-catalog:8083` in `.env`, to include the slot queries):

```powershell
docker compose --profile patients --profile medp up --build --wait ms-auth ms-medical-professionals
docker compose exec -T ms-medp-db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "INSERT INTO specialties (id, name) VALUES (''<uuid>'', ''K6 load specialty'') ON CONFLICT DO NOTHING"'
```

3. Set `MEDP_LOAD_SPECIALTY_ID=<uuid>` in `.env` and run:

```powershell
docker compose --profile patients --profile medp --profile load-test run --rm --no-deps ms-medp-k6
```

By default the run ramps to 5 virtual users for 5 seconds and holds for 10 seconds. The summary is written to `artifacts/load-tests/ms-medical-professionals/summary.json`.

`MEDP_LOAD_MAX_VUS`, `MEDP_LOAD_RAMP_DURATION`, `MEDP_LOAD_STEADY_DURATION`, `MEDP_LOAD_P95_THRESHOLD_MS` (default 1000), and `MEDP_LOAD_ERROR_RATE_THRESHOLD` (default 0.01) configure the run. The defaults are starting values, not a capacity guarantee.

### CI and QA

- `Backend LT` starts MS-Auth (seeded with CI-only passwords), MS-Patients, MS-MedicalProfessionals, and MS-Service-Catalog from the candidate images, creates the specialty, and runs the k6 suites, including the slot queries.
- `Backend LT on QA` has the `MS-MedicalProfessionals load on QA` job (also selectable with `test_mode: medp`). It uses the GitHub `QA` environment variables `MS_MEDP_BASE_URL`, `MS_AUTH_BASE_URL`, `MS_MEDP_K6_SPECIALTY_ID`, `MS_MEDP_K6_MAX_VUS`, `MS_MEDP_K6_RAMP_DURATION`, `MS_MEDP_K6_STEADY_DURATION`, `MS_MEDP_K6_P95_THRESHOLD_MS`, and `MS_MEDP_K6_ERROR_RATE_THRESHOLD`, and the secrets `MS_MEDP_K6_ADMIN_USERNAME`, `MS_MEDP_K6_ADMIN_PASSWORD`, `MS_MEDP_K6_OPHTHALMOLOGIST_USERNAME`, and `MS_MEDP_K6_OPHTHALMOLOGIST_PASSWORD`. It fails when a threshold is exceeded and uploads a report named after the candidate commit SHA.

---

# MS-Service-Catalog tests

How to run the test layers of `services/ms-service-catalog` locally and where they run in CI.

| Layer | Jira | Location | Local command | CI workflow |
| --- | --- | --- | --- | --- |
| Unit | `SRVC-TES-01` | `src/test/java/org/foraf/srvc/unit` (`*UnitTest`) | `./mvnw -Dtest='*UnitTest' test` | `Backend UT` (`backend-unit.yml`) |
| Functional API and gRPC | `SRVC-TES-02` | `src/test/java/org/foraf/srvc/functional` (`*IntegrationTest`) | `./mvnw -Dtest='*IntegrationTest' test` | `Backend FT` (`backend-functional.yml`) |
| Load (k6) | `SRVC-TES-03` | `tests/load/ms-service-catalog` | `docker compose ... run --rm ms-srvc-k6` (see below) | `Backend LT` (`backend-load.yml`) and `Backend LT on QA` (`backend-load-qa.yml`) |

Run the Maven commands from `services/ms-service-catalog`. Unit tests need no infrastructure. Functional tests need Docker running: they start the real service against throwaway PostgreSQL, Redis, and RabbitMQ Testcontainers, a local stand-in for MS-Medical-Professionals, and the real gRPC server on a free port, and they sign their own test JWTs.

## Unit tests

JUnit 5 and Mockito tests for the domain and application layers: the standard price rules (range, two decimals, repeated price is a no-op), service validation (positive duration, code and name limits, compatible specialty normalization), the audit and compatibility policies (every rejection reason and its evaluation order), the command and query handlers (unique code and name, active specialty checks, no-op updates, audit entries, change events, inactive service filtering), the cache-aside compatibility lists with their fallback when MS-Medical-Professionals fails, and the gRPC validation service mapping of results and failures to responses and statuses. They start no HTTP or gRPC server, Spring context, or external service.

## Functional API and gRPC tests

`@SpringBootTest` with MockMvc and a real gRPC client. They cover the catalog REST API (create, update, status change, public reads, inactive service visibility, duplicate code and name conflicts also under concurrent requests, validation, the audit trail), the compatibility endpoints (roles, token and correlation id relay, cache-aside with its time to live, directory failures as `503` and `403`), the Redis eviction triggered by service changes and by the `medp.specialist.*` events, the catalog events published to RabbitMQ, and `CatalogValidationService` (authentication, roles, malformed ids, every rejection reason, service data, `UNAVAILABLE` on directory failures and timeouts, and the circuit breaker).

## Load tests (k6)

`catalog-load.js` ramps up virtual users that each own an isolated service and repeat: anonymous catalog reads (service list, service detail, specialty list), a real service change (its duration) by an administrator, and two compatibility reads (`GET /api/v1/services/{id}/specialists`) as an ophthalmologist. The service change evicts the compatibility cache of that virtual user's service, so the first read goes to MS-MedicalProfessionals (cold path) and the second is served from Redis (hot path). Cold and hot reads, catalog reads, and updates each have their own p95 latency and failure-rate thresholds, so cache effectiveness shows up as the gap between the cold and hot latencies.

Tokens are not forged: `setup()` signs in the seeded `admin.test` and `ophthalmologist.test` accounts through MS-Auth and creates one service per virtual user. `teardown()` deactivates them, so a run leaves nothing active in the public catalog. The services use the seeded Retina specialty unless `SRVC_LOAD_SPECIALTY_ID` is set. The gRPC validation service is covered by the functional tests, not by k6.

### Local run

1. In the repository-root `.env`, enable the MS-Auth seed (`AUTH_SEED_ENABLED=true` plus the `AUTH_SEED_*_PASSWORD` values, and the JWT keys described in the root `README.md`), then set `SRVC_LOAD_ADMIN_PASSWORD` and `SRVC_LOAD_OPHTHALMOLOGIST_PASSWORD` to the same passwords as the admin and ophthalmologist seed values.
2. Start the services (MS-MedicalProfessionals is needed for the cold compatibility reads) and run k6. The `patients` profile is only there because Compose validates every `load-test` service; MS-Patients is not started:

```powershell
docker compose --profile medp --profile srvc up --build --wait ms-auth ms-medical-professionals ms-service-catalog
docker compose --profile patients --profile medp --profile srvc --profile load-test run --rm --no-deps ms-srvc-k6
```

By default the run ramps to 5 virtual users for 5 seconds and holds for 10 seconds. The summary (requests, latency percentiles, and failure rates per group) is written to `artifacts/load-tests/ms-service-catalog/summary.json`.

`SRVC_LOAD_MAX_VUS`, `SRVC_LOAD_RAMP_DURATION`, `SRVC_LOAD_STEADY_DURATION`, `SRVC_LOAD_P95_THRESHOLD_MS` (default 1000), and `SRVC_LOAD_ERROR_RATE_THRESHOLD` (default 0.01) configure the run. The defaults are starting values, not a capacity guarantee.

### CI and QA

- `Backend LT` also starts MS-MedicalProfessionals and MS-Service-Catalog from the candidate images and runs `ms-srvc-k6` after the other suites.
- `Backend LT on QA` has the `MS-Service-Catalog load on QA` job (also selectable with `test_mode: srvc`). It uses the GitHub `QA` environment variables `MS_SRVC_BASE_URL`, `MS_AUTH_BASE_URL`, `MS_SRVC_K6_SPECIALTY_ID` (optional), `MS_SRVC_K6_MAX_VUS`, `MS_SRVC_K6_RAMP_DURATION`, `MS_SRVC_K6_STEADY_DURATION`, `MS_SRVC_K6_P95_THRESHOLD_MS`, and `MS_SRVC_K6_ERROR_RATE_THRESHOLD`, and the secrets `MS_SRVC_K6_ADMIN_USERNAME`, `MS_SRVC_K6_ADMIN_PASSWORD`, `MS_SRVC_K6_OPHTHALMOLOGIST_USERNAME`, and `MS_SRVC_K6_OPHTHALMOLOGIST_PASSWORD`. The job is skipped while `MS_SRVC_BASE_URL` is not defined, which is the case until `SRVC-INFRA-01` and `SRVC-INFRA-02` deploy the service to QA. Once it runs, it fails when a threshold is exceeded and uploads a report named after the candidate commit SHA.
