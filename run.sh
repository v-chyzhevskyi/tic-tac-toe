#!/usr/bin/env bash
# Builds both services and runs them locally: engine on 8081, session (page + API) on 8080.
# Needs only a JDK (the Gradle wrapper provisions everything else). Ctrl+C stops both.
set -euo pipefail
cd "$(dirname "$0")"

ENGINE_PORT="${ENGINE_PORT:-8081}"
SESSION_PORT="${SESSION_PORT:-8080}"

./gradlew -q :engine-service:bootJar :session-service:bootJar

pids=()
cleanup() {
  trap - INT TERM EXIT
  echo
  echo "Stopping services..."
  for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
  wait 2>/dev/null || true
}
trap cleanup INT TERM EXIT

wait_healthy() { # name port
  for _ in $(seq 1 60); do
    if curl -fs "http://localhost:$2/actuator/health" | grep -q '"UP"'; then echo "$1 is up on :$2"; return 0; fi
    sleep 1
  done
  echo "$1 did not become healthy on :$2" >&2
  return 1
}

PORT="$ENGINE_PORT" java -jar engine-service/build/libs/engine-service.jar &
pids+=($!)
wait_healthy engine "$ENGINE_PORT"

PORT="$SESSION_PORT" ENGINE_BASE_URL="http://localhost:$ENGINE_PORT" java -jar session-service/build/libs/session-service.jar &
pids+=($!)
wait_healthy session "$SESSION_PORT"

echo
echo "Open http://localhost:$SESSION_PORT/ (Ctrl+C to stop)"
wait
