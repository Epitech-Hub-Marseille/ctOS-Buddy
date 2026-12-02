#!/bin/sh
# Starts the Node reference server from ctos-api-contract and runs the Java client against it.
# Needs a JDK on PATH and `npm run build` done in ctos-api-contract.
# Usage: scripts/interop.sh [path/to/ctos-api-contract]
set -e
cd "$(dirname "$0")/.."
CONTRACT="${1:-../ctos-api-contract}"
PORT=18090
KEY_FILE="$(mktemp)"
trap 'rm -f "$KEY_FILE"; kill "$SERVER_PID" 2>/dev/null || true' EXIT

node tools/interop-server.mjs "$PORT" "$KEY_FILE" "$CONTRACT" &
SERVER_PID=$!
while ! grep -q . "$KEY_FILE" 2>/dev/null; do sleep 0.2; done
sleep 0.5

./gradlew --no-daemon -q :link:interop \
  -PinteropArgs="ws://127.0.0.1:$PORT/api/ws/device link/src/test/resources/link-fixture.json $KEY_FILE"
wait "$SERVER_PID"
