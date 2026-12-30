FROM node:24-alpine AS build
WORKDIR /app

# npm workspaces need the root manifest and lockfile. Copy only the workspace
# manifests required to install the web dependencies.
COPY package.json package-lock.json ./
COPY clients/web/package.json clients/web/package.json
COPY clients/desktop/package.json clients/desktop/package.json
COPY services/ms-auth/package.json services/ms-auth/package.json
COPY services/ms-patients/package.json services/ms-patients/package.json
RUN npm ci --workspace foraf-date-web

WORKDIR /app/clients/web
COPY clients/web/ ./

ARG VITE_API_BASE_URL=/api/auth
ENV VITE_API_BASE_URL=${VITE_API_BASE_URL}
ARG VITE_STRIPE_PUBLISHABLE_KEY=
ENV VITE_STRIPE_PUBLISHABLE_KEY=${VITE_STRIPE_PUBLISHABLE_KEY}
RUN npm run build

FROM nginx:1.27-alpine
COPY clients/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/clients/web/dist /usr/share/nginx/html
EXPOSE 80
