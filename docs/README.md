# MS-MedicalProfessionals tests

How to run the three test layers of `services/ms-medical-professionals` locally and where they run in CI.

| Layer | Jira | Location | Local command | CI workflow |
| --- | --- | --- | --- | --- |
| Unit | `MEDP-TES-01` | `src/test/java/org/foraf/medp/unit` (`*UnitTest`) | `./mvnw -Dtest='*UnitTest' test` | `Backend UT` (`backend-unit.yml`) |
| Functional API | `MEDP-TES-02` | `src/test/java/org/foraf/medp/functional` (`*IntegrationTest`) | `./mvnw -Dtest='*IntegrationTest' test` | `Backend FT` (`backend-functional.yml`) |
| Load (k6) | `MEDP-TES-03` | `tests/load/ms-medical-professionals` | `docker compose ... run --rm ms-medp-k6` (see below) | `Backend LT` (`backend-load.yml`) and `Backend LT on QA` (`backend-load-qa.yml`) |

Run the Maven commands from `services/ms-medical-professionals`. Unit tests need no infrastructure. Functional tests need Docker running: they start the real service against throwaway PostgreSQL, Redis, and RabbitMQ Testcontainers and sign their own test JWTs.

## Unit tests

JUnit 5 and Mockito tests for the domain and application layers: specialist state rules, weekly schedule and block validation, role and ownership checks (`Caller`), and the command and query handlers. They start no HTTP server, Spring context, or external service.

## Functional API tests

`@SpringBootTest` with MockMvc. They cover specialists, weekly schedules, and schedule blocks: status codes and JSON bodies (`200`, `201`, `400`, `401`, `403`, `404`, `409`), RBAC and agenda ownership, duplicate licenses, overlapping blocks (including concurrent requests), cache eviction, and the RabbitMQ events. Slot queries are added once `MEDP-DEV-04` exists.

## k6 load tests

`agenda-load.js` ramps up virtual users that each own an isolated specialist and repeat: directory query, weekly schedule replacement, block creation, and block release. Thresholds (p95 latency and error rate) are configurable.

Tokens are not forged: `setup()` signs in the seeded `admin.test` and `ophthalmologist.test` accounts through MS-Auth and registers one specialist per virtual user with a unique license number. `teardown()` deactivates them, and every block is released, so a run leaves nothing active.

A specialty must already exist, because the service has no endpoint to create them. Pass its id as `MEDP_LOAD_SPECIALTY_ID`.

### Local run

1. In the repository-root `.env`, enable the MS-Auth seed (`AUTH_SEED_ENABLED=true` plus the `AUTH_SEED_*_PASSWORD` values, and the JWT keys described in the root `README.md`), then set `MEDP_LOAD_ADMIN_PASSWORD` and `MEDP_LOAD_OPHTHALMOLOGIST_PASSWORD` to the same passwords as the admin and ophthalmologist seed values.
2. Start the services and create the specialty:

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

- `Backend LT` starts MS-Auth (seeded with CI-only passwords), MS-Patients, and MS-MedicalProfessionals from the candidate images, creates the specialty, and runs the three k6 suites.
- `Backend LT on QA` has the `MS-MedicalProfessionals load on QA` job (also selectable with `test_mode: medp`). It uses the GitHub `QA` environment variables `MS_MEDP_BASE_URL`, `MS_AUTH_BASE_URL`, `MS_MEDP_K6_SPECIALTY_ID`, `MS_MEDP_K6_MAX_VUS`, `MS_MEDP_K6_RAMP_DURATION`, `MS_MEDP_K6_STEADY_DURATION`, `MS_MEDP_K6_P95_THRESHOLD_MS`, and `MS_MEDP_K6_ERROR_RATE_THRESHOLD`, and the secrets `MS_MEDP_K6_ADMIN_USERNAME`, `MS_MEDP_K6_ADMIN_PASSWORD`, `MS_MEDP_K6_OPHTHALMOLOGIST_USERNAME`, and `MS_MEDP_K6_OPHTHALMOLOGIST_PASSWORD`. It fails when a threshold is exceeded and uploads a report named after the candidate commit SHA.

---

# MS-Service-Catalog tests

How to run the test layers of `services/ms-service-catalog` locally and where they run in CI. The load layer is added by `SRVC-TES-03`.

| Layer | Jira | Location | Local command | CI workflow |
| --- | --- | --- | --- | --- |
| Unit | `SRVC-TES-01` | `src/test/java/org/foraf/srvc/unit` (`*UnitTest`) | `./mvnw -Dtest='*UnitTest' test` | `Backend UT` (`backend-unit.yml`) |
| Functional API and gRPC | `SRVC-TES-02` | `src/test/java/org/foraf/srvc/functional` (`*IntegrationTest`) | `./mvnw -Dtest='*IntegrationTest' test` | `Backend FT` (`backend-functional.yml`) |

Run the Maven commands from `services/ms-service-catalog`. Unit tests need no infrastructure. Functional tests need Docker running: they start the real service against throwaway PostgreSQL, Redis, and RabbitMQ Testcontainers, a local stand-in for MS-Medical-Professionals, and the real gRPC server on a free port, and they sign their own test JWTs.

## Unit tests

JUnit 5 and Mockito tests for the domain and application layers: service validation (non-negative price, positive duration, code and name limits, compatible specialty normalization), the audit and compatibility policies (every rejection reason and its evaluation order), the command and query handlers (unique code and name, active specialty checks, no-op updates, audit entries, change events, inactive service filtering), the cache-aside compatibility lists with their fallback when MS-Medical-Professionals fails, and the gRPC validation service mapping of results and failures to responses and statuses. They start no HTTP or gRPC server, Spring context, or external service.

## Functional API and gRPC tests

`@SpringBootTest` with MockMvc and a real gRPC client. They cover the catalog REST API (create, update, status change, public reads, inactive service visibility, duplicate code and name conflicts also under concurrent requests, validation, the audit trail), the compatibility endpoints (roles, token and correlation id relay, cache-aside with its time to live, directory failures as `503` and `403`), the Redis eviction triggered by service changes and by the `medp.specialist.*` events, the catalog events published to RabbitMQ, and `CatalogValidationService` (authentication, roles, malformed ids, every rejection reason, service data, `UNAVAILABLE` on directory failures and timeouts, and the circuit breaker).
