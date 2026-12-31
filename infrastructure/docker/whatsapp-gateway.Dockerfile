# Linked-phone WhatsApp gateway (ADR-0032). Build from the repo root:
#   docker build -f infrastructure/docker/whatsapp-gateway.Dockerfile -t meno-whatsapp-gateway .
FROM node:26-bookworm-slim@sha256:91800df00693b328158b9ed5ed77eb28d63afdba500fed37789eed57dc17e214 AS build
WORKDIR /src
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0
# Node 25 and later no longer include corepack.
RUN npm install -g corepack@0.37.0 && corepack enable
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
COPY apps/whatsapp-gateway/package.json apps/whatsapp-gateway/
RUN pnpm install --frozen-lockfile --ignore-scripts --filter @marunthagam/whatsapp-gateway
COPY apps/whatsapp-gateway/ apps/whatsapp-gateway/
RUN pnpm --filter @marunthagam/whatsapp-gateway build \
 && rm -rf node_modules apps/whatsapp-gateway/node_modules \
 && pnpm install --frozen-lockfile --ignore-scripts --prod --filter @marunthagam/whatsapp-gateway

FROM node:26-bookworm-slim@sha256:91800df00693b328158b9ed5ed77eb28d63afdba500fed37789eed57dc17e214
WORKDIR /app
COPY --from=build /src/node_modules node_modules
COPY --from=build /src/apps/whatsapp-gateway apps/whatsapp-gateway
RUN mkdir /data && chown node:node /data
USER node
WORKDIR /app/apps/whatsapp-gateway
ENV NODE_ENV=production MENO_WHATSAPP_DATA_DIR=/data PORT=8090
VOLUME /data
EXPOSE 8090
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD ["node", "-e", "fetch('http://127.0.0.1:'+process.env.PORT+'/health').then(r=>process.exit(r.ok?0:1),()=>process.exit(1))"]
CMD ["node", "dist/main.js"]
