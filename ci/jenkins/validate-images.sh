#!/usr/bin/env bash
set -euo pipefail

report="image-validation.txt"
: > "$report"
fail=0
prefix="${IMAGE_PREFIX:-bloodnet}"
sha="${GIT_COMMIT:?GIT_COMMIT is not set}"

check_image() {
    local name="$1"
    local require_app_user="$2"
    local image="${prefix}/${name}:${sha}"
    if ! docker image inspect "$image" >/dev/null 2>&1; then
        echo "MISSING ${image}" | tee -a "$report"
        fail=1
        return
    fi
    local user health
    user="$(docker image inspect --format '{{.Config.User}}' "$image")"
    health="$(docker image inspect --format '{{if .Config.Healthcheck}}yes{{else}}no{{end}}' "$image")"
    echo "${image} user='${user}' healthcheck=${health}" | tee -a "$report"
    if [[ "$health" != "yes" ]]; then
        echo "FAIL ${image} has no HEALTHCHECK" | tee -a "$report"
        fail=1
    fi
    if [[ "$require_app_user" == "yes" && "$user" != "app" ]]; then
        echo "FAIL ${image} runtime user is '${user}', expected app" | tee -a "$report"
        fail=1
    fi
}

check_image gateway yes
check_image service-donneurs yes
check_image service-demandes yes
check_image service-don-stock yes
check_image service-cnts yes
check_image frontend no
echo "NOTE: frontend is nginx:1.27-alpine. Its user is reported and is not required to be app." | tee -a "$report"

echo "----- image validation -----"
cat "$report"
exit "$fail"
