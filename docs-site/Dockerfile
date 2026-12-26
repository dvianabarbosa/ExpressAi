# docs-site image: Node builds the static Starlight site, nginx serves it.
# No secrets, no upstreams, no volumes. Content gates run inside the build.
FROM node:22-alpine AS build
WORKDIR /site
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run translate:check
RUN npm run build

FROM nginx:alpine
# Rendered by the image's own entrypoint. The port is configurable for hosts where the containers
# share one network namespace and :80 belongs to the router (Lightsail container services).
COPY nginx.conf /etc/nginx/templates/default.conf.template
ENV DOCS_PORT=80 NGINX_ENVSUBST_FILTER=^DOCS_PORT$
COPY --from=build /site/dist /usr/share/nginx/html
EXPOSE 80
