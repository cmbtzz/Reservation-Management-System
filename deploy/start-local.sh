#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -e .env ]]; then
  (umask 077; printf 'DB_PASSWORD=%s\nDB_ROOT_PASSWORD=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -hex 24)" > .env)
fi
if ! grep -q '^RMS_JWT_SECRET=' .env; then
  printf '\nRMS_JWT_SECRET=%s\n' "$(openssl rand -hex 32)" >> .env
fi
mkdir -p deploy/tls
if [[ ! -s deploy/tls/tls.key || ! -s deploy/tls/tls.crt ]]; then
  openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj '/CN=localhost' -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' -keyout deploy/tls/tls.key -out deploy/tls/tls.crt
fi
docker compose up --build -d
