# Runs the function on a developer machine; AWS packages only src/ and its dependencies.
FROM node:24-alpine
WORKDIR /app
# npm workspaces need the root manifest and lockfile.
COPY package.json package-lock.json ./
COPY functions/receipt-pdf/package.json functions/receipt-pdf/package.json
RUN npm ci --workspace receipt-pdf --omit=dev
COPY functions/receipt-pdf/local.mjs functions/receipt-pdf/
COPY functions/receipt-pdf/src functions/receipt-pdf/src
USER node
CMD ["node", "functions/receipt-pdf/local.mjs"]
