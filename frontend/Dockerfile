FROM node:20-alpine AS base

# --- Dependencies ---
FROM base AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --legacy-peer-deps

# --- Builder ---
FROM base AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
# NEXT_PUBLIC_* are baked at build time. Defaults produce the standard ExpressAi image;
# the HRExpress image (hrapp.expressai.bot) overrides them via --build-arg, e.g.
#   docker build --build-arg NEXT_PUBLIC_PRODUCT_FLAVOR=HR \
#     --build-arg NEXT_PUBLIC_APP_URL=https://hrapp.expressai.bot \
#     --build-arg NEXT_PUBLIC_APP_HOST=hrapp.expressai.bot \
#     --build-arg NEXT_PUBLIC_SITE_URL=https://hr.expressai.bot -t danilosviana/expressasi:hr .
ARG NEXT_PUBLIC_APP_URL=https://app.expressai.bot
ARG NEXT_PUBLIC_SITE_URL=https://www.expressai.bot
ARG NEXT_PUBLIC_APP_HOST=app.expressai.bot
ARG NEXT_PUBLIC_PRODUCT_FLAVOR=EXPRESSAI
# Off by default: the Facebook Login product must be added to the Meta app, its
# permissions moved to Advanced Access, and the callback URI registered before the
# button can work anywhere — including hrapp.expressai.bot, a separate build of this
# same tree whose callback URI is never registered. Enabling it is a deliberate,
# per-build operator act via --build-arg, never a default.
ARG NEXT_PUBLIC_FACEBOOK_LOGIN=
# Operator identity and analytics (see frontend/.env.example). All empty by default: no
# analytics script, no WhatsApp call to action, no operator name or contact in the pages.
ARG NEXT_PUBLIC_ANALYTICS_IDS=
ARG NEXT_PUBLIC_CONTACT_WHATSAPP=
ARG NEXT_PUBLIC_OPERATOR_NAME=
ARG NEXT_PUBLIC_CONTACT_EMAIL=
ARG NEXT_PUBLIC_CONTACT_PHONE=
# Where this instance's source code is published (AGPL-3.0 §13). Empty: the upstream repository.
ARG NEXT_PUBLIC_SOURCE_URL=
ENV NEXT_PUBLIC_APP_URL=$NEXT_PUBLIC_APP_URL
ENV NEXT_PUBLIC_ANALYTICS_IDS=$NEXT_PUBLIC_ANALYTICS_IDS
ENV NEXT_PUBLIC_CONTACT_WHATSAPP=$NEXT_PUBLIC_CONTACT_WHATSAPP
ENV NEXT_PUBLIC_OPERATOR_NAME=$NEXT_PUBLIC_OPERATOR_NAME
ENV NEXT_PUBLIC_CONTACT_EMAIL=$NEXT_PUBLIC_CONTACT_EMAIL
ENV NEXT_PUBLIC_CONTACT_PHONE=$NEXT_PUBLIC_CONTACT_PHONE
ENV NEXT_PUBLIC_SOURCE_URL=$NEXT_PUBLIC_SOURCE_URL
ENV NEXT_PUBLIC_SITE_URL=$NEXT_PUBLIC_SITE_URL
ENV NEXT_PUBLIC_APP_HOST=$NEXT_PUBLIC_APP_HOST
ENV NEXT_PUBLIC_PRODUCT_FLAVOR=$NEXT_PUBLIC_PRODUCT_FLAVOR
ENV NEXT_PUBLIC_FACEBOOK_LOGIN=$NEXT_PUBLIC_FACEBOOK_LOGIN
RUN npx prisma generate
RUN npm run build

# --- Runner ---
FROM base AS runner
WORKDIR /app
ENV NODE_ENV=production
ENV HOSTNAME=0.0.0.0
ENV PORT=3001

RUN addgroup --system --gid 1001 nodejs
RUN adduser --system --uid 1001 nextjs

# Copy standalone output
COPY --from=builder /app/.next/standalone ./
COPY --from=builder /app/.next/static ./.next/static
COPY --from=builder /app/public ./public
COPY --from=builder /app/prisma ./prisma
# The Instagram Lab renderer reads its artboards from disk at request time, by a filename it
# computes at runtime. Next's tracer does pick the directory up today, but nothing in the
# module graph forces it to, so copy it explicitly rather than depend on that.
COPY --from=builder /app/lib/ig-templates ./lib/ig-templates

# Chromium for the Instagram Lab renderer — OFF by default.
#
# It adds ~150MB to this image and spikes 150-250MB of RSS per render, on a node the backend JVM
# already shares with a 1GB heap. So it is opt-in per build rather
# than carried by every deploy: pass --build-arg WITH_CHROMIUM=1 when you actually want the
# renderer running in the cloud. Without it the Lab still lists, publishes and schedules posts;
# only generating and redrawing need this, and the backend refuses those anyway unless
# expressai.features.instagram-lab-enabled is on.
#
# Installed from Alpine's repo rather than letting puppeteer download its own build: that one is
# glibc-linked and will not run on musl. puppeteer-core stays in the image either way — it is a
# client library measured in KB; the browser was the weight.
ARG WITH_CHROMIUM=
RUN if [ -n "$WITH_CHROMIUM" ]; then \
      apk add --no-cache chromium nss freetype harfbuzz ca-certificates font-noto-emoji; \
    fi
ENV PUPPETEER_SKIP_DOWNLOAD=true
ENV PUPPETEER_EXECUTABLE_PATH=/usr/bin/chromium-browser

USER nextjs
EXPOSE 3001

CMD ["node", "server.js"]
