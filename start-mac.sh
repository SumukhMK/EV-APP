#!/usr/bin/env bash
# Starts the whole stack in Docker (Postgres, API, web app) and waits until
# every service is healthy.
#
#   ./start-mac.sh          build and start, then print the address
#   ./start-mac.sh stop     stop everything (the database keeps its data)
#   ./start-mac.sh logs     follow the API and web logs
#
# Needs Docker Desktop. Runs `docker compose --profile full` from backend/.
set -euo pipefail

cd "$(dirname "$0")/backend"
COMPOSE=(docker compose --profile full)

case "${1:-start}" in
  stop)
    "${COMPOSE[@]}" down
    exit 0
    ;;
  logs)
    exec "${COMPOSE[@]}" logs -f api web
    ;;
  start) ;;
  *)
    echo "Usage: $0 [start|stop|logs]" >&2
    exit 2
    ;;
esac

if ! docker info >/dev/null 2>&1; then
  echo "Docker is not running. Starting Docker Desktop..."
  open -a Docker
  for _ in $(seq 1 60); do
    docker info >/dev/null 2>&1 && break
    sleep 2
  done
  if ! docker info >/dev/null 2>&1; then
    echo "Docker Desktop did not start within 2 minutes. Start it by hand and run this again." >&2
    exit 1
  fi
fi

for port in 5173 8080 5433; do
  # lsof exits 1 for a free port; under pipefail that must not end the script.
  owner=$(lsof -nP -iTCP:"$port" -sTCP:LISTEN 2>/dev/null | awk 'NR==2 {print $1" (pid "$2")"}' || true)
  if [[ -n "$owner" && "$owner" != com.docke* ]]; then
    echo "Port $port is already used by $owner. Stop it (an earlier npm run dev or mvnw spring-boot:run?) and run this again." >&2
    exit 1
  fi
done

echo "Building and starting Postgres, API and web app. The first build takes a few minutes..."
"${COMPOSE[@]}" up -d --build --wait --wait-timeout 600

cat <<'EOF'

FleeTech is up.
  App:      http://localhost:5173
  API:      http://localhost:8080/api/v1
  Sign in:  priya@g1mobility.in / demo-build   (local seed account)

  Logs:     ./start-mac.sh logs
  Stop:     ./start-mac.sh stop
EOF
