#!/usr/bin/env bash
set -euo pipefail

docker build \
    -f frontend/Dockerfile \
    --build-arg "USE_MOCKS=${USE_MOCKS:-false}" \
    --build-arg "API_BASE_URL=${API_BASE_URL:-http://localhost:8080}" \
    --build-arg "HOSPITAL_ID=${HOSPITAL_ID:-lieu-chu-hbs}" \
    --build-arg "HOSPITAL_NAME=${HOSPITAL_NAME:-CHU Habib Bourguiba Sfax}" \
    --build-arg "CENTRE_ID=${CENTRE_ID:-1}" \
    -t "${IMAGE_PREFIX:-bloodnet}/frontend:${GIT_COMMIT:?GIT_COMMIT is not set}" \
    frontend
