# Router container — the container service's single public endpoint.
# Terminating TLS is the load balancer's job; this speaks plain HTTP on :80.
FROM nginx:1.27-alpine

# envsubst, used by entrypoint.sh to render the config template.
RUN apk add --no-cache gettext \
    && rm -f /etc/nginx/conf.d/default.conf

COPY nginx.conf.template  /etc/nginx/nginx.conf.template
COPY docs.conf.template   /etc/nginx/docs.conf.template
COPY proxy.conf           /etc/nginx/snippets/proxy.conf
COPY block-scanners.conf  /etc/nginx/snippets/block-scanners.conf
COPY entrypoint.sh        /entrypoint.sh

RUN chmod +x /entrypoint.sh

EXPOSE 80

ENTRYPOINT ["/entrypoint.sh"]
