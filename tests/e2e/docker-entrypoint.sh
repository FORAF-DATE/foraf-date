#!/usr/bin/env bash
# Usage: docker-entrypoint.sh [web|desktop|all|inspect] [Playwright arguments, for example --grep "price"]
set -euo pipefail

suite=${1:-all}
shift || true

# The Desktop app calls the services on localhost; in the container they live behind their Compose names.
forward() {
    socat "TCP-LISTEN:$1,fork,reuseaddr" "TCP:$2:$1" &
}
forward 8080 "${E2E_AUTH_HOST:-ms-auth}"
forward 8081 "${E2E_PATIENTS_HOST:-ms-patients}"
forward 8082 "${E2E_MEDP_HOST:-ms-medical-professionals}"
forward 8083 "${E2E_CATALOG_HOST:-ms-service-catalog}"
forward 8084 "${E2E_APPT_HOST:-ms-appointments}"
forward 8085 "${E2E_PAY_HOST:-ms-payments}"
forward 8086 "${E2E_MREC_HOST:-ms-medical-records}"
forward 8087 "${E2E_CORD_HOST:-ms-clinical-orders}"
# Result files go straight to the storage, at the localhost address the service signs (it listens on 5000 inside).
socat TCP-LISTEN:4570,fork,reuseaddr "TCP:${E2E_S3_HOST:-ms-cord-s3}:5000" &

status=0
case "$suite" in
    web)     npm run test:web -- "$@" || status=$? ;;
    desktop) xvfb-run --auto-servernum npm run test:desktop -- "$@" || status=$? ;;
    all)
        npm run test:web -- "$@" || status=$?
        xvfb-run --auto-servernum npm run test:desktop -- "$@" || status=$?
        ;;
    inspect) xvfb-run --auto-servernum node desktop/inspect-views.mjs "$@" || status=$? ;;
    *) echo "Unknown suite '$suite': use web, desktop, all or inspect" >&2; status=2 ;;
esac
exit "$status"
