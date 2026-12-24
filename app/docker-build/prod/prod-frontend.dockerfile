# build stage
FROM node:26.15.1-alpine AS build-stage
WORKDIR /app
COPY ./frontend/package*.json ./
# Exactly the locked dependencies (spec 0037).
RUN npm ci
COPY frontend/. .
# Only the two settings the build needs, as build arguments from docker-compose.yaml; never the whole
# app/.env, which holds the database and admin passwords (spec 0037).
ARG VITE_APP_BASE_URL
ARG VITE_APP_API_ENDPOINT
RUN test -n "$VITE_APP_BASE_URL" && test -n "$VITE_APP_API_ENDPOINT" \
 && printf 'VITE_APP_BASE_URL=%s\nVITE_APP_API_ENDPOINT=%s\n' "$VITE_APP_BASE_URL" "$VITE_APP_API_ENDPOINT" > .env \
 && npm run build

# production stage
FROM nginx:1.30.9-alpine AS production-stage
COPY --from=build-stage /app/dist /usr/share/nginx/html
COPY --chmod=755 docker-build/19-backend.envsh /docker-entrypoint.d/
COPY docker-build/prod/nginx.conf /etc/nginx/templates/default.conf.template
EXPOSE 8080
CMD ["nginx", "-g", "daemon off;"]
