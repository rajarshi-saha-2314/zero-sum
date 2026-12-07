#!/usr/bin/env bash
# Stops the ngrok tunnel and the demo stack. Data volumes are kept.
set -uo pipefail
cd "$(dirname "$0")/.."
if [[ -f .demo/ngrok.pid ]]; then
  kill "$(cat .demo/ngrok.pid)" 2>/dev/null && echo "ngrok stopped."
  rm -f .demo/ngrok.pid
fi
docker compose -f docker-compose.yml -f deploy/docker-compose.demo.yml stop
echo "Demo stack stopped (data kept; 'docker compose down -v' deletes it)."
