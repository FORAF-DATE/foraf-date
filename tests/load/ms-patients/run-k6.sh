#!/bin/sh
set -eu

if [ -z "${PATIENTS_LOAD_RUN_ID:-}" ]; then
    PATIENTS_LOAD_RUN_ID="$(date +%s)-$$"
fi
export PATIENTS_LOAD_RUN_ID

case "${PATIENTS_LOAD_MODE:-load}" in
    load)
        script=/scripts/profile-load.js
        ;;
    welcome-smoke)
        script=/scripts/welcome-smoke.js
        ;;
    *)
        echo "PATIENTS_LOAD_MODE must be 'load' or 'welcome-smoke'" >&2
        exit 2
        ;;
esac

exec k6 run \
    --env "PATIENTS_LOAD_MODE=${PATIENTS_LOAD_MODE:-load}" \
    --env "PATIENTS_LOAD_BASE_URL=${PATIENTS_LOAD_BASE_URL:-}" \
    --env "PATIENTS_LOAD_AUTH_BASE_URL=${PATIENTS_LOAD_AUTH_BASE_URL:-}" \
    --env "PATIENTS_LOAD_USERNAME_PREFIX=${PATIENTS_LOAD_USERNAME_PREFIX:-}" \
    --env "PATIENTS_LOAD_AUTH_PASSWORD=${PATIENTS_LOAD_AUTH_PASSWORD:-}" \
    --env "PATIENTS_LOAD_GMAIL_BASE=${PATIENTS_LOAD_GMAIL_BASE:-}" \
    --env "PATIENTS_LOAD_MAX_VUS=${PATIENTS_LOAD_MAX_VUS:-5}" \
    --env "PATIENTS_LOAD_RAMP_DURATION=${PATIENTS_LOAD_RAMP_DURATION:-5s}" \
    --env "PATIENTS_LOAD_STEADY_DURATION=${PATIENTS_LOAD_STEADY_DURATION:-10s}" \
    --env "PATIENTS_LOAD_P95_THRESHOLD_MS=${PATIENTS_LOAD_P95_THRESHOLD_MS:-1000}" \
    --env "PATIENTS_LOAD_ERROR_RATE_THRESHOLD=${PATIENTS_LOAD_ERROR_RATE_THRESHOLD:-0.01}" \
    --env "PATIENTS_LOAD_RUN_ID=${PATIENTS_LOAD_RUN_ID}" \
    --env "PATIENTS_LOAD_WEBHOOK_MODE=${PATIENTS_LOAD_WEBHOOK_MODE:-}" \
    --env "TEST_CANDIDATE_SHA=${TEST_CANDIDATE_SHA:-local}" \
    "$script"
