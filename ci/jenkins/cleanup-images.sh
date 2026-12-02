#!/usr/bin/env bash
set -euo pipefail

if [[ -z "${GIT_COMMIT:-}" ]]; then
    echo "No commit SHA recorded. Skipping image cleanup."
    exit 0
fi

prefix="${IMAGE_PREFIX:-bloodnet}"
docker image rm -f \
    "${prefix}/frontend:${GIT_COMMIT}" \
    "${prefix}/gateway:${GIT_COMMIT}" \
    "${prefix}/service-donneurs:${GIT_COMMIT}" \
    "${prefix}/service-demandes:${GIT_COMMIT}" \
    "${prefix}/service-don-stock:${GIT_COMMIT}" \
    "${prefix}/service-cnts:${GIT_COMMIT}" \
    >/dev/null 2>&1 || true
echo "Removed pipeline image tags for ${GIT_COMMIT}, if they existed."
