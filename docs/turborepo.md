# Turborepo

The repository is an npm workspaces monorepo orchestrated with
[Turborepo](https://turborepo.com/). Every client (`clients/*`) and every Maven
microservice (`services/*`) is a Turbo package, so a single command can build,
test and cache the whole repository.

## Requirements

| Tool | Version |
|---|---|
| Node.js | 24 (20.19 minimum) |
| npm | 11.19.1 (pinned by `packageManager` in `package.json`) |
| Java | 21 |
| Docker | Only for `turbo run test` (Testcontainers) |

## Layout

```text
.
├── package.json          # workspaces, root scripts and Turbo version
├── package-lock.json     # single lockfile of the monorepo
├── turbo.json            # shared pipeline
├── scripts/
│   └── mvn.cjs           # cross-platform Maven Wrapper launcher
├── clients/
│   ├── web/              # uses the root turbo.json (Vite infers VITE_*)
│   ├── desktop/          # uses the root turbo.json (Vite infers VITE_*)
│   └── android/          # own turbo.json: cap:sync and CAPACITOR_SERVER_URL
└── services/             # each one has its own package.json and turbo.json
    ├── ms-auth/
    ├── ms-patients/
    ├── ms-medical-professionals/
    ├── ms-service-catalog/
    └── ms-appointments/
```

Every package needs a `package.json` because npm workspaces uses it as the
identity of the workspace. A per-package `turbo.json` is optional: only
`android` (it defines `cap:sync`, which the root does not have) and the Maven
services (they add the root POM to the Java tasks) have one.

The workspaces are declared in the root `package.json`:

```json
"workspaces": ["clients/*", "services/*"]
```

## Installation

One installation from the root covers every package. Do not run `npm install`
inside `clients/*` or `services/*`.

```powershell
npm ci
```

`npm ci` uses the root `package-lock.json`. npm 11.19 requires install scripts
to be approved; the `allowScripts` field of the root `package.json` pins the
approved versions (`electron`, `esbuild`, `electron-winstaller`). If npm asks
about scripts, install the pinned version:

```powershell
npm install --global npm@11.19.1
```

## Commands

Run all of them from the repository root.

| Command | What it does |
|---|---|
| `npm run build` | `turbo run build` in every package |
| `npm run test:unit` | Fast unit tests (Vitest and Maven `*UnitTest`) |
| `npm run test` | Full suite: Vitest and Maven with Testcontainers |
| `npm run typecheck` | TypeScript of web and desktop |
| `npm run verify` | `mvnw verify` in every Java service |
| `npm run clean` | Deletes `dist/`, `release/`, `target/`, and similar outputs |
| `npm run dev` | Persistent development servers |
| `npm run graph` | Prints the task graph (`--graph`) |

Turbo can also be called directly to filter:

```powershell
# One package
npx turbo run build --filter=foraf-date-web
npx turbo run build --filter=@foraf-date/ms-auth

# A package and its internal dependencies
npx turbo run build --filter=@foraf-date/ms-patients...

# Only what uncommitted changes, or changes against a branch, affect
npx turbo run build --filter='...[HEAD^]'
npx turbo run build --filter='...[origin/dev]'

# Show the plan without running anything
npx turbo run build --dry=json
```

`futureFlags.strictTaskEntrypointSelection` is enabled, so only the packages that
declare the script of a task enter its graph. That is why Android does not show
up in `turbo run build` (it has no `build` script) but does in
`turbo run cap:sync`.

## Tasks, inputs and outputs

The pipeline lives in `turbo.json`, and each package can extend it with its own
`turbo.json`.

| Task | Depends on | Cached outputs |
|---|---|---|
| `build` | `^build` | `dist/**`, `dist-electron/**`, `release/**`, `target/**` |
| `test` | `build`, `^build` | none at the root; Java services add `target/surefire-reports/**` and `target/failsafe-reports/**` |
| `test:unit` | `build`, `^build` | none at the root; Java services add `target/surefire-reports/**` |
| `typecheck` | `^build` | none (only the logs are reused) |
| `verify` | `build`, `^build` | `target/**` |
| `clean` | — | Not cached |
| `dev` | — | Not cached, persistent |
| `cap:sync` | `foraf-date-web#build` | `app/src/main/assets/public/**`, `capacitor.config.json`, `capacitor.plugins.json`, `app/src/main/res/xml/config.xml` |

### Java and Maven

Each service exposes npm scripts that delegate to `scripts/mvn.cjs`, which picks
`mvnw` or `mvnw.cmd` for the platform:

| Script | Maven command |
|---|---|
| `build` | `mvnw -B -DskipTests package` |
| `test` | `mvnw -B test` |
| `test:unit` | `mvnw -B -Dtest=*UnitTest test` |
| `verify` | `mvnw -B verify` (includes the Testcontainers integration tests) |
| `clean` | `mvnw -B clean` |

The `turbo.json` of each service adds the root POM as an input:

```json
{
  "extends": ["//"],
  "tasks": {
    "build": { "inputs": ["$TURBO_DEFAULT$", "$TURBO_ROOT$/pom.xml"] },
    "test": { "inputs": ["$TURBO_DEFAULT$", "$TURBO_ROOT$/pom.xml"] }
  }
}
```

A change in `pom.xml` therefore invalidates the cache of the Java services and
not the one of the JavaScript clients. It is not declared in
`globalDependencies`, which would invalidate the whole monorepo.

### Environment variables

Turborepo applies framework inference per package: when it detects Vite, it adds
the `VITE_*` prefix to the cache key, so web and desktop do not declare each
variable.

Capacitor is not an inferred framework, so `CAPACITOR_SERVER_URL` is declared in
`clients/android/turbo.json`. When it is set, Capacitor generates a
`capacitor.config.json` that loads the web app from that URL instead of the
bundled assets; without the declaration, the cache could reuse a sync that points
to another server.

Rule of thumb:

- `VITE_*` in a Vite package: no need to declare it.
- Any other variable that changes the result of a task: declare it in `env`.

## Cache

Turbo stores outputs and logs in `.turbo/cache` (ignored by Git and Docker).
Repeating a task without changes reports `>>> FULL TURBO`.

| Change | Result |
|---|---|
| Only a file of `services/ms-auth` | `ms-auth` misses; the other packages hit |
| Only a file of `clients/web/src` | `foraf-date-web` misses; the services and desktop hit |
| Only the root `pom.xml` | The Java services miss; the clients hit |

`npm run clean` does not delete `.turbo`. Delete that folder by hand to drop the
Turbo cache too.

### Cache in CI

`.github/workflows/ci.yml` installs from the root, restores `.turbo/cache` with
`actions/cache` and runs the same pipeline as a local run:

```text
npx turbo run lint typecheck test:unit build
```

The cache key is `runner.os` plus the commit SHA, with `restore-keys` to reuse
the most recent cache of the same platform.

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| `Could not find a valid Docker environment` in `turbo run test` | Start Docker Desktop, or use `npm run test:unit` to skip Testcontainers. |
| `[mvn] Maven Wrapper not found` | Run the script from a package under `services/*` through Turbo or npm and check that `mvnw` and `mvnw.cmd` exist. |
| `EACCES` on `mvnw` in Linux or macOS | The wrapper must be executable: `git update-index --chmod=+x services/*/mvnw`. |
| `npm ci` fails because of blocked scripts | Use the pinned npm (`npm install --global npm@11.19.1`); the approved versions are in `allowScripts`. |
| The Windows installer fails with `Electron version ... is a range` | `electron-builder` cannot resolve a hoisted Electron range. Keep an exact version in `clients/desktop/package.json` and update the lockfile. |
| A task is never cached | Check that its outputs are declared and that the variables it reads are in `env`. |
| `VITE_*` changed in `.env` and the build did not | Turbo hashes the exported variables, not the ignored `.env` file. Export the variable before running Turbo or force it with `npx turbo run build --force`. |
| `--filter='...[HEAD]'` selects everything | Uncommitted changes in root manifests or the lockfile. Commit them or compare against another ref (`...[origin/dev]`). |
| Android does not show up in `turbo run build` | Intended: it has no `build` script. Use `turbo run cap:sync --filter=foraf-date-android`. |
