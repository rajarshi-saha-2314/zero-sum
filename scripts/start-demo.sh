#!/usr/bin/env bash
# Starts the public demo: Docker stack (demo override) -> wait for the gateway -> ngrok tunnel.
# Prerequisites: .env, deploy/ngrok/ngrok.yml (from the .example), `ngrok config add-authtoken` done once.
set -euo pipefail
cd "$(dirname "$0")/.."

TUNNEL_CONFIG=deploy/ngrok/ngrok.yml
[[ -f .env ]] || { echo ".env missing: copy .env.example and fill it in." >&2; exit 1; }
[[ -f $TUNNEL_CONFIG ]] || { echo "$TUNNEL_CONFIG missing: copy ngrok.yml.example and set your domain." >&2; exit 1; }
command -v ngrok >/dev/null || { echo "ngrok is not installed or not on PATH." >&2; exit 1; }
DOMAIN=$(sed -n 's/^[[:space:]]*domain:[[:space:]]*\([^[:space:]]*\).*/\1/p' "$TUNNEL_CONFIG" | head -1)
[[ $DOMAIN != *"<NGROK_DOMAIN>"* ]] || { echo "Set your static domain in $TUNNEL_CONFIG." >&2; exit 1; }

if [[ $(ls ./*-service/target/*-SNAPSHOT.jar api-gateway/target/*-SNAPSHOT.jar 2>/dev/null | wc -l) -lt 5 ]]; then
  echo "Building service jars..."
  ./mvnw -B -q package -DskipTests
fi

echo "Starting Docker stack (demo profile)..."
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml up -d --build

echo "Waiting for the gateway on http://localhost:8080/readyz ..."
deadline=$((SECONDS + 300))
until curl -fsS http://localhost:8080/readyz 2>/dev/null | grep -q UP; do
  (( SECONDS < deadline )) || { echo "Gateway not healthy after 5 minutes: docker compose logs api-gateway" >&2; exit 1; }
  sleep 3
done
echo "Gateway is UP."

# ngrok's own config (holding the authtoken) plus the tunnel definition. The token never enters this repo.
DEFAULT_CONFIG=$(ngrok config check | sed 's/.*at[[:space:]]*//')
mkdir -p .demo
nohup ngrok start zerosum --config "$DEFAULT_CONFIG" --config "$TUNNEL_CONFIG" --log .demo/ngrok.log >/dev/null 2>&1 &
echo $! > .demo/ngrok.pid
sleep 4
kill -0 "$(cat .demo/ngrok.pid)" 2>/dev/null || { echo "ngrok exited: see .demo/ngrok.log" >&2; exit 1; }

echo
echo "Public API:    https://$DOMAIN/api/v1/...   (health: https://$DOMAIN/readyz)"
echo "Frontend:      your Vercel URL (its /api rewrite points at the domain above)"
echo "Grafana:       http://localhost:3001 (this laptop only)"
echo "Stop with:     scripts/stop-demo.sh"
