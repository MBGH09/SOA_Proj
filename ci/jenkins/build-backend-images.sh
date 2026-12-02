#!/usr/bin/env bash
set -euo pipefail

for module in gateway service-donneurs service-demandes service-don-stock service-cnts; do
    echo "Building ${module} with context . and dockerfile ${module}/Dockerfile"
    docker build \
        -f "${module}/Dockerfile" \
        -t "${IMAGE_PREFIX:-bloodnet}/${module}:${GIT_COMMIT:?GIT_COMMIT is not set}" \
        .
done
