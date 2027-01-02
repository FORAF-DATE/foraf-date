# End-to-end tests

Playwright tests that drive the real clients against the real services of the Docker Compose stack.

| Folder | Client | What it covers |
| --- | --- | --- |
| `web/` | Web (Chromium); the mobile app is the same Web build, so it has no tests of its own | Patient registration, sign-in, private access and sign-out; patient profile completion and edition; duplicate identity numbers; booking, rescheduling, cancelling and «Mis citas»; «Mi historial» with live updates; «Mis órdenes» (download, upload, live review) and the public order check |
| `desktop/` | Desktop (Electron) | Administrator, ophthalmologist and receptionist journeys: catalog and price, profile, weekly schedule and blocks, services attended, live updates, specialist activation; appointment management (booking, check-in by patient name, administrator exceptions), today's board and consultation, appointment rules and flagged appointments; the ophthalmologist's clinical history and consultation record; issuing an order and reviewing its results |

## Run in the container (same as CI)

`tests/e2e/Dockerfile` builds the Playwright image with the Desktop app built inside it. The `e2e` service of `compose.yml` reads the `E2E_*` and `AUTH_SEED_*` values from the repository-root `.env` (see `.env.example`).

```bash
docker compose --profile patients --profile medp --profile srvc --profile appt --profile mrec --profile cord --profile e2e up --build --wait ms-auth ms-patients ms-medical-professionals ms-service-catalog ms-appointments ms-medical-records ms-clinical-orders web
docker compose --profile patients --profile medp --profile srvc --profile appt --profile mrec --profile cord --profile e2e run --build --rm --no-deps e2e [web|desktop|all]
```

Reports and traces are written to `artifacts/e2e/`. A failing test makes the container exit with a non-zero code. In CI the containers are isolated from any developer data: `scripts/ci-env.sh` writes a fresh `.env.ci`, and `tests/compose.ci.yml` adds the webhook sink used by MS-Patients.

## Run on the host

```bash
npm ci
npm run install:browsers --workspace foraf-date-e2e
npm run test:web --workspace foraf-date-e2e       # starts the Vite dev server unless E2E_BASE_URL is set
npm run build:desktop --workspace foraf-date-e2e
npm run test:desktop --workspace foraf-date-e2e
```

The services must be running and the `AUTH_SEED_*` values of `.env` must be exported in the shell. The Desktop case that sends a directory notice is skipped unless `AUTH_INTERNAL_SHARED_SECRET` (the secret `ms-auth` was started with) is exported too; `E2E_AUTH_NOTICE_URL` overrides its address. `E2E_AUTH_URL`, `E2E_PATIENTS_URL`, `E2E_CATALOG_URL`, `E2E_MEDP_URL`, `E2E_APPT_URL`, `E2E_MREC_URL`, `E2E_CORD_URL` and `E2E_DESKTOP_APP_DIR` override the defaults used by the Desktop tests.

## Notes

- The consultation journeys of `records.spec.ts` and `orders.spec.ts` need a check-in, so outside clinic hours they are skipped.
- `web/payments.spec.ts` and `desktop/payments.spec.ts` are skipped unless `E2E_PAYMENTS=true` (the agent's `run_e2e` does not set it). They need `APPT_PAYMENT_REQUIRED=true`, `PAY_GATEWAY=stripe`, the Stripe test keys (with `VITE_STRIPE_PUBLISHABLE_KEY`), a price, the `pay` profile and `stripe listen` forwarding to `localhost:8085/api/v1/payments/webhooks/stripe`. The other booking journeys expect payments off.

- The Web run first waits until MS-Auth and MS-Patients answer through the site (`web/global-setup.ts`), so it can be started right after the stack.
- Each test creates its own data and restores what it changes. A run that is stopped halfway can leave an account disabled (`ACCOUNT_DISABLED` on sign-in); enable it again from the Desktop or start from an empty stack with `docker compose down -v`.
- The container forwards `localhost:8080-8087` and the result storage (`localhost:4570`) to the services, because the built Desktop app calls them on `localhost`.
- The appointment journeys that block a schedule need `MEDP_SCHEDULE_EVENTS_ENABLED=true`; `tests/compose.ci.yml` sets it.

## Agent (MCP)

`/.mcp.json` registers two MCP servers for Claude Code (approve them the first time the project opens):

| Server | What it gives the agent |
| --- | --- |
| `playwright` | The official Playwright MCP: open the Web client in a browser, read the page, click, fill forms, take screenshots and read console and network. It uses the Chrome installed on the machine. The Electron Desktop app cannot be driven this way; use `run_e2e` for it. |
| `foraf-e2e` (`tests/e2e/agent/server.mjs`) | `stack_status`, `service_health`, `service_logs` (filterable), `db_tables` and `db_query` (one read-only SELECT, WITH, EXPLAIN or SHOW statement on the auth, patients, medp, srvc, appt, mrec or cord database), `rabbitmq_queues`, `run_e2e` (web, desktop or all, optionally one test by title with `grep`, with a clear PASSED or FAILED result) and `e2e_report` (error context, screenshot and trace names of the failed tests) and `inspect_desktop` (opens the Electron app as each role, visits every section without submitting anything and reports its structure, console errors, failed requests and a screenshot in `artifacts/e2e/test-results/desktop-views`). |

Start the stack first (see above), then ask the agent to run the E2E tests and, when one fails, to find the cause: it can read the logs of the service involved, check the rows the test created and look at the RabbitMQ queues. The server only runs `docker compose` commands and calls the published health ports; it never changes data (database statements run inside a read-only transaction that is rolled back) and it reads no credentials.

`opencode/AGENT.md` holds the instructions the agent follows (including which views to test); `opencode.json` in the repository root connects OpenCode to the MCP servers and loads that file.

### Claude Code or OpenCode

```bash
npm ci
claude     # Claude Code, reads .mcp.json
opencode   # OpenCode, reads opencode.json and opencode/AGENT.md
```

Run either from the repository root. In OpenCode, type `/e2e` and the agent does the whole job by itself: it checks the stack, runs the tests, opens each Web view, diagnoses any failure and writes only the problems it found to `opencode/results.md`. The stack must be running first. With OpenCode, choose any model (a free or local one works) with `/models`; the tools do not depend on the model.
