# Loup Garou World — frontend (Vue app served by nginx, which forwards /api to the backend).
#   docker build -t lgw-frontend frontend
#   docker run -p 5173:80 -e BACKEND_URL=http://backend:8080 lgw-frontend

# --- Build: dist/ ---
FROM node:lts-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# --- Run ---
FROM nginx:alpine
COPY docker/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /src/dist /usr/share/nginx/html
ENV BACKEND_URL=http://backend:8080
EXPOSE 80
HEALTHCHECK --interval=3s --timeout=3s --start-period=5s --retries=20 \
  CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
