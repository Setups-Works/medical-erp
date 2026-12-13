#!/usr/bin/env bash
# Validates the nginx config with `nginx -t` in a throwaway container (SEC-10). Needs Docker; touches nothing else.
# Uses a self-signed certificate generated into a temp dir and a fake "api" host, so no real cert or network is used.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
IMAGE="nginx:1.27.3-alpine"   # keep equal to the image pinned in the compose files
docker run --rm -v "$tmp:/out" --entrypoint sh "$IMAGE" -c \
  'apk add --no-cache openssl >/dev/null && openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=test \
   -keyout /out/privkey.pem -out /out/fullchain.pem 2>/dev/null && chmod 644 /out/*.pem'
docker run --rm --add-host api:127.0.0.1 \
  -v "$here/nginx.conf:/etc/nginx/nginx.conf:ro" \
  -v "$here/conf.d:/etc/nginx/conf.d:ro" \
  -v "$here/snippets:/etc/nginx/snippets:ro" \
  -v "$tmp:/etc/nginx/tls:ro" \
  "$IMAGE" nginx -t
