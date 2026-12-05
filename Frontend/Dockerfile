# syntax=docker/dockerfile:1
FROM node:22-alpine AS build
WORKDIR /workspace
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# "true" incluye el botón "Cargar ejemplo LAT" en el build (demo, D22). Va después de npm ci
# para no invalidar la caché de dependencias.
ARG VITE_DEMO=false
ENV VITE_DEMO=$VITE_DEMO
RUN npm run build

FROM nginx:stable-alpine
# Sin root (Trivy DS-0002): nginx corre como el usuario nginx (uid 101) y escucha en 8080.
# Se quita la directiva "user" (solo aplica a root) y se le da al usuario su caché, logs y PID.
# apk upgrade toma los parches de seguridad de Alpine del día del build (job imagen, Trivy).
RUN apk upgrade --no-cache && sed -i '/^user /d' /etc/nginx/nginx.conf     && touch /run/nginx.pid     && chown -R 101:101 /var/cache/nginx /var/log/nginx /run/nginx.pid
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /workspace/dist /usr/share/nginx/html/app
USER 101
EXPOSE 8080
