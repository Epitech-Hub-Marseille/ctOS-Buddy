#!/bin/sh
# Checks the SIP client against a throwaway Asterisk: registration, a call it answers by itself, sound
# both ways, and hanging up from either side. Needs Docker. Removes its containers when done.
# Usage: scripts/phone-test.sh   (after ./gradlew :link:testClasses)
set -e
cd "$(dirname "$0")/.."

NETWORK=ctos-phone-test
PBX=ctos-test-pbx
PHONE=ctos-test-phone
PASSWORD="$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
CLASSES="$PWD/link/build/classes/java"

cleanup() {
  docker rm -f "$PBX" "$PHONE" >/dev/null 2>&1 || true
  docker network rm "$NETWORK" >/dev/null 2>&1 || true
}
trap cleanup EXIT
cleanup

docker build -q -t ctos-test-pbx tools/asterisk >/dev/null
docker network create "$NETWORK" >/dev/null
docker run -d --name "$PBX" --network "$NETWORK" -e PBX_PASSWORD="$PASSWORD" ctos-test-pbx >/dev/null

pbx() { docker exec "$PBX" asterisk -rx "$1"; }

wait_for() { # description, command
  for _ in $(seq 1 40); do
    if eval "$2" >/dev/null 2>&1; then return 0; fi
    sleep 1
  done
  echo "timed out waiting for $1" >&2
  docker logs "$PHONE" 2>&1 | tail -20 >&2
  exit 1
}

wait_for "Asterisk" 'pbx "core waitfullybooted"'

run_call() { # who hangs up: hang-up (the robot) or wait (the server)
  docker rm -f "$PHONE" >/dev/null 2>&1 || true
  docker run -d --name "$PHONE" --network "$NETWORK" -v "$CLASSES:/classes:ro" eclipse-temurin:17-jre \
    java -cp /classes/main:/classes/test com.ctos.buddy.link.phone.PhoneMain "$PBX" 5060 6001 "$PASSWORD" "$1" >/dev/null
  wait_for "the registration" 'pbx "pjsip show contacts" | grep -q "6001/sip"'
  pbx "channel originate PJSIP/6001 extension 600@ctos-test" >/dev/null
  if [ "$1" = wait ]; then
    wait_for "the call" 'docker logs "$PHONE" 2>&1 | grep -q "phone IN_CALL"'
    sleep 5
    pbx "channel request hangup all" >/dev/null
  fi
  status="$(docker wait "$PHONE")"
  docker logs "$PHONE" 2>&1
  [ "$status" = 0 ]
}

echo "--- the robot hangs up"
run_call hang-up
echo "--- the server hangs up"
run_call wait
echo "--- wrong password"
docker rm -f "$PHONE" >/dev/null
docker run -d --name "$PHONE" --network "$NETWORK" -v "$CLASSES:/classes:ro" eclipse-temurin:17-jre \
  java -cp /classes/main:/classes/test com.ctos.buddy.link.phone.PhoneMain "$PBX" 5060 6001 wrong wait >/dev/null
wait_for "the refusal" 'docker logs "$PHONE" 2>&1 | grep -q "refused the extension or password"'
docker logs "$PHONE" 2>&1
echo "all phone checks ok"
