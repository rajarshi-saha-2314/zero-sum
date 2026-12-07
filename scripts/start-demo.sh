#!/usr/bin/env bash
# Starts the public demo: Docker stack (demo override) -> wait for the gateway -> ngrok tunnel -> check the chain.
# Everything comes from .env: NGROK_AUTHTOKEN, NGROK_DOMAIN, LOCAL_GATEWAY_URL, LOCAL_FRONTEND_URL, VERCEL_APP_URL.
set -euo pipefail
cd "$(dirname "$0")/.."

[[ -f .env ]] || { echo ".env missing: copy .env.example and fill it in." >&2; exit 1; }
setting() { # value of KEY in .env (last wins), quotes stripped; empty if unset
  sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" .env | tail -1 | tr -d '\r' | sed "s/^[\"']//; s/[\"']\$//; s/[[:space:]]*\$//"
}
TOKEN=$(setting NGROK_AUTHTOKEN)
DOMAIN=$(setting NGROK_DOMAIN | sed 's#^https\?://##; s#/*$##')
GATEWAY_URL=$(setting LOCAL_GATEWAY_URL); GATEWAY_URL=${GATEWAY_URL:-http://localhost:8080}; GATEWAY_URL=${GATEWAY_URL%/}
FRONTEND_URL=$(setting LOCAL_FRONTEND_URL); FRONTEND_URL=${FRONTEND_URL:-http://localhost:3000}; FRONTEND_URL=${FRONTEND_URL%/}
VERCEL_URL=$(setting VERCEL_APP_URL); VERCEL_URL=${VERCEL_URL%/}
[[ -n $TOKEN ]] || { echo "Set NGROK_AUTHTOKEN in .env (ngrok dashboard -> Your Authtoken)." >&2; exit 1; }
[[ -n $DOMAIN ]] || { echo "Set NGROK_DOMAIN in .env, e.g. your-name.ngrok-free.app" >&2; exit 1; }
command -v ngrok >/dev/null || { echo "ngrok is not installed or not on PATH." >&2; exit 1; }

# Keep frontend/vercel.json pointing at NGROK_DOMAIN (Vercel can't read .env).
if ! grep -q "https://$DOMAIN/api/:path\*" frontend/vercel.json; then
  sed -i.bak "s#https://[^/\"]*/api/:path\*#https://$DOMAIN/api/:path*#" frontend/vercel.json && rm -f frontend/vercel.json.bak
  echo "WARNING: frontend/vercel.json now points at $DOMAIN. Commit and push it so Vercel redeploys:" >&2
  echo "  git add frontend/vercel.json && git commit -m 'Point Vercel rewrite at ngrok domain' && git push" >&2
fi

echo "Starting Docker stack (demo profile)..."
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml up -d --build

echo "Waiting for the gateway on $GATEWAY_URL/readyz ..."
deadline=$((SECONDS + 300))
until curl -fsS "$GATEWAY_URL/readyz" 2>/dev/null | grep -q UP; do
  (( SECONDS < deadline )) || { echo "Gateway not healthy after 5 minutes: docker compose logs api-gateway" >&2; exit 1; }
  sleep 3
done
echo "Gateway is UP."

# The token is handed to the ngrok process only, via its environment.
mkdir -p .demo
PORT=${GATEWAY_URL##*:}
NGROK_AUTHTOKEN="$TOKEN" nohup ngrok http "$PORT" --url "https://$DOMAIN" --log .demo/ngrok.log >/dev/null 2>&1 &
echo $! > .demo/ngrok.pid

deadline=$((SECONDS + 30))
until curl -fsS -H 'ngrok-skip-browser-warning: true' "https://$DOMAIN/readyz" 2>/dev/null | grep -q UP; do
  kill -0 "$(cat .demo/ngrok.pid)" 2>/dev/null || { echo "ngrok exited: see .demo/ngrok.log" >&2; exit 1; }
  (( SECONDS < deadline )) || { echo "Tunnel not answering at https://$DOMAIN/readyz: see .demo/ngrok.log" >&2; exit 1; }
  sleep 2
done
echo "Tunnel OK: https://$DOMAIN"
if [[ -n $VERCEL_URL ]]; then
  code=$(curl -s -o /dev/null -w '%{http_code}' -H 'ngrok-skip-browser-warning: true' "$VERCEL_URL/api/v1/accounts" || true)
  if [[ $code == 401 ]]; then echo "Vercel rewrite OK: $VERCEL_URL/api -> tunnel -> gateway"
  else echo "WARNING: Vercel /api returned $code. Is frontend/vercel.json committed with this domain and deployed?" >&2; fi
fi

echo
echo "Demo app:      ${VERCEL_URL:-(set VERCEL_APP_URL in .env)}"
echo "Public API:    https://$DOMAIN/api/v1/..."
echo "Local app:     $FRONTEND_URL (start with: docker compose --profile local-ui up -d frontend)"
echo "Local API:     $GATEWAY_URL"
echo "Grafana:       http://localhost:3001 (this laptop only)"
echo "Stop with:     scripts/stop-demo.sh"
