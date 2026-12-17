# The web app as static files behind nginx, for the local Docker stack
# (backend/docker-compose.yml, profile `full`). The deployed site does not use
# this: CI builds dist/ and hands it to Netlify.
#
# Built with the repo root as the context (frontend/app as the build argument):
# src/theme/tokens.ts and src/lib/labels.ts re-export from packages/shared,
# which lives outside frontend/app.

FROM node:22-alpine AS build
ARG APP_DIR=frontend/app
WORKDIR /app

# Lockfile first, so an edit to src/ does not reinstall every package.
COPY ${APP_DIR}/package.json ${APP_DIR}/package-lock.json ./
RUN npm ci

COPY packages ./packages
COPY ${APP_DIR} .

# Baked into the bundle at build time, and read by the *browser*, so it is the
# API's address as seen from the host machine, not from inside Docker.
ARG VITE_API_BASE=http://localhost:8080/api/v1
ENV VITE_API_BASE=${VITE_API_BASE}
RUN npm run build

FROM nginx:1.27-alpine AS runtime
ARG APP_DIR=frontend/app
COPY ${APP_DIR}/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
