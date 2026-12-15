# The web app as static files behind nginx, for the local Docker stack
# (backend/docker-compose.yml, profile `full`). The deployed site does not use
# this: CI builds dist/ and hands it to Netlify.

FROM node:22-alpine AS build
WORKDIR /app

# Lockfile first, so an edit to src/ does not reinstall every package.
COPY package.json package-lock.json ./
RUN npm ci

COPY . .

# Baked into the bundle at build time, and read by the *browser*, so it is the
# API's address as seen from the host machine, not from inside Docker.
ARG VITE_API_BASE=http://localhost:8080/api/v1
ENV VITE_API_BASE=${VITE_API_BASE}
RUN npm run build

FROM nginx:1.27-alpine AS runtime
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
