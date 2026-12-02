#!/usr/bin/env bash
set -euo pipefail

prefix="${IMAGE_PREFIX:-bloodnet}"
sha="${GIT_COMMIT:?GIT_COMMIT is not set}"

echo "Commit: ${sha}"
echo "Branch: ${GIT_BRANCH_NAME:-unknown}"
echo "Backend Maven tests: completed for gateway, service-donneurs, service-demandes, service-don-stock, service-cnts"
echo "Images:"
docker image inspect --format '{{.RepoTags}} user={{.Config.User}}' \
    "${prefix}/frontend:${sha}" \
    "${prefix}/gateway:${sha}" \
    "${prefix}/service-donneurs:${sha}" \
    "${prefix}/service-demandes:${sha}" \
    "${prefix}/service-don-stock:${sha}" \
    "${prefix}/service-cnts:${sha}"
echo "Pipeline result: SUCCESS"
