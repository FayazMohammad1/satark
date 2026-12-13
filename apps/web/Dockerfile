FROM debian:bookworm-slim AS media
RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng python3-pil fonts-dejavu-core && rm -rf /var/lib/apt/lists/*
COPY eval/media /fixtures
RUN /fixtures/build.sh
FROM node:26-bookworm-slim AS build
WORKDIR /src/apps/web
COPY apps/web/package*.json ./
RUN npm install
COPY apps/web .
COPY packages/contracts/generated/typescript /src/packages/contracts/generated/typescript
COPY eval/chats.json /src/eval/chats.json
COPY --from=media /fixtures/kyc.png /fixtures/kyc.wav /fixtures/manifest.json ./public/samples/
ENV NEXT_TELEMETRY_DISABLED=1
RUN npm run build
FROM node:26-bookworm-slim
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1
COPY --from=build /src/apps/web ./
HEALTHCHECK --interval=5s --timeout=4s CMD node -e "fetch('http://127.0.0.1:3000/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"
CMD ["npm","start"]
