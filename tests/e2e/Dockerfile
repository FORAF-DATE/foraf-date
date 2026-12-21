# Runs the Playwright E2E tests (Web and Desktop) against the services of the Compose stack.
# Build context: the repository root. The image version must match @playwright/test in package-lock.json.
FROM mcr.microsoft.com/playwright:v1.65.2-noble

# socat makes the services reachable as localhost, which is where the built Desktop app looks for them;
# unzip unpacks the Electron binary.
RUN apt-get update \
    && apt-get install -y --no-install-recommends socat unzip \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# npm workspaces need the root manifest, the lockfile and the manifest of every workspace.
COPY package.json package-lock.json ./
COPY clients/desktop/package.json clients/desktop/package.json
COPY clients/web/package.json clients/web/package.json
COPY services/ms-auth/package.json services/ms-auth/package.json
COPY services/ms-medical-professionals/package.json services/ms-medical-professionals/package.json
COPY services/ms-patients/package.json services/ms-patients/package.json
COPY services/ms-service-catalog/package.json services/ms-service-catalog/package.json
COPY tests/e2e/package.json tests/e2e/package.json
COPY tests/e2e/agent/package.json tests/e2e/agent/package.json
RUN npm ci --workspace foraf-date-e2e --workspace foraf-date-desktop \
    # npm does not run the Electron install script here, and its own unzip ends early on this image:
    # download the binary with the installer, then unpack it with unzip.
    && (node node_modules/electron/install.js || true) \
    && unzip -q -o /root/.cache/electron/*/electron-v*-linux-x64.zip -d node_modules/electron/dist \
    && printf electron > node_modules/electron/path.txt

# The Desktop tests start the built app with Electron.
COPY clients/desktop/ clients/desktop/
RUN npm run build --workspace foraf-date-desktop

COPY tests/e2e/ tests/e2e/
WORKDIR /app/tests/e2e
ENTRYPOINT ["bash", "/app/tests/e2e/docker-entrypoint.sh"]
CMD ["all"]
