#!/usr/bin/env bash
set -euo pipefail

echo "Branch (HEAD): ${GIT_BRANCH_NAME:-unknown}"
echo "Jenkins BRANCH_NAME: ${BRANCH_NAME:-n/a}"
echo "Jenkins GIT_BRANCH: ${GIT_BRANCH:-n/a}"
echo "Commit: ${GIT_COMMIT:?GIT_COMMIT is not set}"
git log -1 --decorate --oneline
