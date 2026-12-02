#!/usr/bin/env bash
set -euo pipefail

if ! docker info >/dev/null 2>&1; then
    echo "The Jenkins agent cannot access the Docker daemon."
    echo "Grant the OS user that runs the agent permission to use Docker, then rerun."
    exit 1
fi
docker version
docker compose version

required=(
    gateway/Dockerfile
    service-donneurs/Dockerfile
    service-demandes/Dockerfile
    service-don-stock/Dockerfile
    service-cnts/Dockerfile
    frontend/Dockerfile
)
for dockerfile in "${required[@]}"; do
    if [[ ! -f "$dockerfile" ]]; then
        echo "Missing Dockerfile: $dockerfile"
        exit 1
    fi
    echo "Found $dockerfile"
done

if [[ -f service-don-stock/service-don-stock/Dockerfile ]]; then
    echo "Ignoring unused nested Dockerfile: service-don-stock/service-don-stock/Dockerfile"
fi

# docker-compose.yml uses :? for these names. The stub is only for rendering
# the file. It is not a credential and it does not start PostgreSQL.
export POSTGRES_USER="${POSTGRES_USER:-compose-validate}"
export POSTGRES_PASSWORD="${POSTGRES_PASSWORD:-compose-validate}"
docker compose config --quiet
echo "docker-compose.yml is valid."
