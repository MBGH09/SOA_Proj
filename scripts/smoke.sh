#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

cleanup() {
  docker compose down -v --remove-orphans
}
trap cleanup EXIT

if [ ! -f .env ]; then
  cp .env.example .env
fi

envfile="$(mktemp)"
tr -d '\r' < .env > "$envfile"
set -a
# shellcheck disable=SC1091
. "$envfile"
set +a
rm -f "$envfile"

gateway="http://localhost:${SERVER_PORT_GATEWAY:-8080}"
: "${DEMO_HOPITAL_PASSWORD:?Set DEMO_HOPITAL_PASSWORD in .env}"

docker compose up -d --build --wait --wait-timeout 300 --remove-orphans

curl -fsS "$gateway/actuator/health"
echo
curl -fsS -X POST "$gateway/api/v1/donneurs" \
  -H "Content-Type: application/json" \
  --data-binary "@tests-manuels/donneur.json"
echo
login_payload="$(python3 -c 'import json, os; print(json.dumps({"username": os.environ.get("DEMO_HOPITAL_USER", "hopital"), "password": os.environ["DEMO_HOPITAL_PASSWORD"]}))')"
hospital_token="$(curl -fsS -X POST "$gateway/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  --data "$login_payload" | python3 -c 'import json, sys; print(json.load(sys.stdin)["token"])')"
curl -fsS -X POST "$gateway/api/v1/demandes" \
  -H "Authorization: Bearer $hospital_token" \
  -H "Content-Type: application/json" \
  --data-binary "@tests-manuels/demande.json"
echo
