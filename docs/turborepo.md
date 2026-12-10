# Turborepo

El repositorio es un monorepo de npm workspaces orquestado con
[Turborepo](https://turborepo.com/). Cada cliente (`clients/*`) y cada
microservicio Maven (`services/*`) es un paquete Turbo, de modo que un único
comando puede construir, probar y cachear todo el repositorio.

## Requisitos

| Herramienta | Versión |
|---|---|
| Node.js | 24 (mínimo 20.19) |
| npm | 11.19.1 (fijada en `package.json` con `packageManager`) |
| Java | 21 |
| Docker | Solo para `turbo run test` (Testcontainers) |

## Estructura

```text
.
├── package.json          # workspaces, scripts raíz y versión de Turbo
├── package-lock.json     # lockfile único del monorepo
├── turbo.json            # pipeline compartido
├── scripts/
│   └── mvn.cjs           # lanzador cross-platform de Maven Wrapper
├── clients/
│   ├── web/
│   │   └── package.json  # usa solo el turbo.json raíz (Vite infiere VITE_*)
│   ├── desktop/
│   │   └── package.json  # usa solo el turbo.json raíz (Vite infiere VITE_*)
│   └── android/
│       ├── package.json
│       └── turbo.json    # tarea cap:sync + CAPACITOR_SERVER_URL
└── services/
    ├── ms-auth/
    │   ├── package.json
    │   └── turbo.json    # añade $TURBO_ROOT$/pom.xml como input
    └── ms-patients/
        ├── package.json
        └── turbo.json    # añade $TURBO_ROOT$/pom.xml como input
```

Cada paquete necesita su `package.json` porque npm workspaces lo usa como
identidad del workspace. El `turbo.json` por paquete es **opcional**: solo lo
tienen `android` (define `cap:sync`, que no existe en el raíz) y los dos
servicios Maven (acotan el POM raíz a Java). Web y desktop no lo necesitan.

Los workspaces se declaran en el `package.json` raíz:

```json
"workspaces": ["clients/*", "services/*"]
```

## Cambios de la migración

Archivos creados o modificados para integrar Turbo con Maven y npm workspaces:

| Área | Cambio |
|---|---|
| Raíz | `package.json` con `workspaces: ["clients/*", "services/*"]`, `packageManager` fijado, `allowScripts` y scripts raíz; un único `package-lock.json`; `turbo.json` con las tareas y `futureFlags`. |
| Puente Maven | `scripts/mvn.cjs` elige `mvnw`/`mvnw.cmd` según la plataforma; cada servicio tiene `package.json` con scripts Maven y un `turbo.json` que añade `$TURBO_ROOT$/pom.xml` como input. |
| Clientes | `turbo.json` propio solo en Android (tarea `cap:sync`); web y desktop usan el raíz y Turbo infiere `VITE_*`. Se añadieron `test:unit` y `clean` a los clientes. |
| Lockfiles | Se eliminaron `clients/*/package-lock.json`; el lockfile raíz es el único. |
| Higiene de caché | `.turbo/` agregado a `.gitignore` y `.dockerignore`; outputs declarados (`dist/**`, `dist-electron/**`, `release/**`, `target/**`, assets de Capacitor). |
| Docker | `clients/web/Dockerfile` instala desde los workspaces de la raíz. |
| CI | `ci.yml` ejecuta `npx turbo run typecheck test:unit build` con caché de `.turbo/cache`; los workflows de deploy y E2E instalan desde la raíz. |
| Compatibilidad | Electron fijado a `35.7.5` exacto (electron-builder no resuelve un rango hoisteado) y `capacitor.settings.gradle` apunta a `../../node_modules`. |

Validación reproducible:

```powershell
npm ci                                  # instalación única desde la raíz
npx turbo run build                     # segunda vez: >>> FULL TURBO
npx turbo run typecheck test:unit build # mismo pipeline que CI
npx turbo run cap:sync --filter=foraf-date-android
npm run build:installer --workspace foraf-date-desktop -- --publish never
```

## Instalación

Una sola instalación desde la raíz cubre todos los paquetes. No ejecutes
`npm install` dentro de `clients/*` ni de `services/*`.

```powershell
npm ci
```

`npm ci` usa `package-lock.json` raíz. La versión 11.19 de npm exige aprobar
los install scripts; el campo `allowScripts` del `package.json` raíz fija las
versiones aprobadas (`electron`, `esbuild`, `electron-winstaller`). Si npm
pregunta por scripts, actualiza npm a la versión fijada:

```powershell
npm install --global npm@11.19.1
```

## Comandos

Todos se ejecutan desde la raíz del repositorio.

| Comando | Qué hace |
|---|---|
| `npm run build` | `turbo run build` en todos los paquetes |
| `npm run test:unit` | Tests unitarios rápidos (Vitest y `*UnitTest` de Maven) |
| `npm run test` | Suite completa: Vitest y Maven con Testcontainers |
| `npm run typecheck` | TypeScript de web y desktop |
| `npm run verify` | `mvnw verify` en cada servicio Java |
| `npm run clean` | Borra `dist/`, `release/`, `target/`, etc. |
| `npm run dev` | Servidores de desarrollo persistentes |
| `npm run graph` | Genera el grafo de tareas (`--graph`) |

También puedes invocar Turbo directamente para filtrar:

```powershell
# Solo un paquete
npx turbo run build --filter=foraf-date-web
npx turbo run build --filter=@foraf-date/ms-auth

# Un paquete y sus dependencias internas
npx turbo run build --filter=@foraf-date/ms-patients...

# Solo lo afectado por cambios sin commitear / respecto a una rama
npx turbo run build --filter='...[HEAD^]'
npx turbo run build --filter='...[origin/dev]'

# Ver el plan sin ejecutar nada
npx turbo run build --dry=json
```

Con `futureFlags.strictTaskEntrypointSelection` activado, solo entran en el
grafo los paquetes que declaran el script de la tarea. Por eso Android no
aparece en `turbo run build` (no tiene script `build`), pero sí en
`turbo run cap:sync`.

## Tareas, inputs y outputs

El pipeline vive en `turbo.json` y cada paquete puede extenderlo con su propio
`turbo.json`.

| Tarea | Dependencias | Outputs cacheados |
|---|---|---|
| `build` | `^build` | `dist/**`, `dist-electron/**`, `release/**`, `target/**` |
| `test` | `build`, `^build` | `[]` en raíz; los servicios Java añaden `target/surefire-reports/**` y `target/failsafe-reports/**` |
| `test:unit` | `build`, `^build` | `[]` en raíz; los servicios Java añaden `target/surefire-reports/**` |
| `typecheck` | `^build` | `[]` (solo se reutilizan los logs) |
| `verify` | `build`, `^build` | `target/**` |
| `clean` | — | No cachea |
| `dev` | — | No cachea, persistente |
| `cap:sync` | `foraf-date-web#build` | `app/src/main/assets/public/**`, `capacitor.config.json`, `capacitor.plugins.json`, `app/src/main/res/xml/config.xml` |

### Java / Maven

Cada servicio expone scripts npm que delegan en `scripts/mvn.cjs`, un lanzador
que elige `mvnw` o `mvnw.cmd` según la plataforma:

| Script | Comando Maven |
|---|---|
| `build` | `mvnw -B -DskipTests package` |
| `test` | `mvnw -B test` (incluye integración con Testcontainers) |
| `test:unit` | `mvnw -B -Dtest=*UnitTest test` |
| `verify` | `mvnw -B verify` |
| `clean` | `mvnw -B clean` |

Los `turbo.json` de `services/*` añaden el POM raíz como input:

```json
{
  "extends": ["//"],
  "tasks": {
    "build": { "inputs": ["$TURBO_DEFAULT$", "$TURBO_ROOT$/pom.xml"] },
    "test": { "inputs": ["$TURBO_DEFAULT$", "$TURBO_ROOT$/pom.xml"] }
  }
}
```

Así, un cambio en `pom.xml` invalida la caché de los servicios Java pero no la
de los clientes JavaScript. No se declaró como `globalDependencies` para no
invalidar todo el monorepo.

### Variables de entorno

Turborepo aplica **Framework Inference por paquete**: si detecta Vite, añade
automáticamente el prefijo `VITE_*` a la clave de caché. Por eso web y desktop
no necesitan declarar cada variable para invalidar correctamente.

`cap:sync` es distinto: **Capacitor no está en la lista de frameworks
inferidos**, así que `CAPACITOR_SERVER_URL` sí debe declararse a mano en
`clients/android/turbo.json`. Si está definida, Capacitor genera un
`capacitor.config.json` que carga la web desde esa URL en lugar de los assets
empaquetados; sin esa variable en `env`, la caché podría reutilizar un sync
apuntando a otro servidor.

Regla práctica:

- `VITE_*` en un paquete Vite: no hace falta declararlas.
- Cualquier otra variable que cambie el resultado de la tarea: declárala en `env`.
- Variables de framework distintas de los prefijos inferidos: decláralas siempre.

## Caché

Turbo guarda artefactos y logs en `.turbo/cache` (ignorado por Git y Docker).
La primera ejecución ejecuta las tareas; la segunda reutiliza la caché:

```text
Tasks:    4 successful, 4 total
Cached:   4 cached, 4 total
  Time:    925ms >>> FULL TURBO
```

Evidencias medidas en este repositorio:

| Comando | Primera ejecución | Repetición |
|---|---|---|
| `npx turbo run build` | `4 successful, 4 total` | `4 cached, 4 total >>> FULL TURBO` |
| `npx turbo run test:unit` | `8 successful, 8 total` | `8 cached, 8 total >>> FULL TURBO` |
| `npx turbo run test` (Java) | `4 successful, 4 total` | `4 cached, 4 total >>> FULL TURBO` |

El aislamiento también se comprobó con `--dry=json`:

| Cambio | Resultado |
|---|---|
| Solo `services/ms-auth/.../MsAuthApplication.java` | `ms-auth` MISS; `ms-patients`, web y desktop HIT |
| Solo `clients/web/src/App.tsx` | `foraf-date-web` MISS; el resto HIT |
| Solo `pom.xml` raíz | ambos servicios Java MISS; clientes JS HIT |

La caché local se puede limpiar con `npm run clean` (no borra `.turbo`). Para
descartar también la caché de Turbo, elimina `.turbo` manualmente.

### Caché en CI

`.github/workflows/ci.yml` instala desde la raíz, restaura `.turbo/cache` con
`actions/cache` y ejecuta el mismo pipeline que en local:

```text
npx turbo run typecheck test:unit build
```

La clave usa `runner.os` + SHA con `restore-keys` para reutilizar la caché
más reciente de la misma plataforma.

## Troubleshooting

| Síntoma | Causa / solución |
|---|---|
| `Could not find a valid Docker environment` en `turbo run test` | Arranca Docker Desktop. Para evitar Testcontainers usa `npm run test:unit`. |
| `[mvn] Maven Wrapper not found` | Ejecuta el script desde un paquete de `services/*` mediante Turbo/npm, no desde otra carpeta. Verifica que exista `mvnw`/`mvnw.cmd`. |
| `EACCES` sobre `mvnw` en Linux/macOS | El wrapper debe estar en modo ejecutable: `git update-index --chmod=+x services/ms-auth/mvnw services/ms-patients/mvnw`. |
| `npm ci` falla por scripts bloqueados | Usa la npm fijada (`npm install --global npm@11.19.1`); las versiones aprobadas viven en `allowScripts`. |
| El instalador Windows falla con `Electron version ... is a range` | `electron-builder` no resuelve Electron hoisteado en un workspace. Mantén una versión exacta en `clients/desktop/package.json` (por ejemplo `35.7.5`, no `^35.0.0`) y actualiza el lockfile. |
| Una tarea no se cachea | Revisa que sus outputs estén declarados y que las variables de entorno que usa estén en `env`. |
| Cambiaste `VITE_*` en `.env` y el build no cambia | Turbo hashea las variables exportadas en el proceso, no el archivo `.env` (ignorado por Git). Exporta la variable antes de ejecutar Turbo o fuerza con `npx turbo run build --force`. |
| `--filter='...[HEAD]'` selecciona todo | Hay cambios sin commitear en manifiestos/lockfile raíz. Haz commit o compara contra otra referencia (`...[origin/dev]`). |
| Android no aparece en `turbo run build` | Es intencional: no tiene script `build` y `strictTaskEntrypointSelection` lo excluye. Usa `turbo run cap:sync --filter=foraf-date-android`. |
| El build de web no ve `.env` raíz | Vite usa `envDir: '../..'`; no muevas ni dupliques el `.env`. Turbo no hashea el contenido de `.env`: si lo cambias, exporta la variable o usa `--force`. |
