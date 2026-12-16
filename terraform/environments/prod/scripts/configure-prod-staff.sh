#!/usr/bin/env bash
set -euo pipefail

: "${AUTH_SEED_ADMIN_USERNAME:?Set AUTH_SEED_ADMIN_USERNAME in the PROD GitHub environment}"
: "${AUTH_SEED_ADMIN_PASSWORD:?Set AUTH_SEED_ADMIN_PASSWORD in the PROD GitHub environment}"
: "${AUTH_SEED_OPHTHALMOLOGIST_USERNAME:?Set AUTH_SEED_OPHTHALMOLOGIST_USERNAME in the PROD GitHub environment}"
: "${AUTH_SEED_OPHTHALMOLOGIST_PASSWORD:?Set AUTH_SEED_OPHTHALMOLOGIST_PASSWORD in the PROD GitHub environment}"
: "${AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME:?Set AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME in the PROD GitHub environment}"
: "${AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD:?Set AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD in the PROD GitHub environment}"
: "${AUTH_SEED_RECEPTIONIST_USERNAME:?Set AUTH_SEED_RECEPTIONIST_USERNAME in the PROD GitHub environment}"
: "${AUTH_SEED_RECEPTIONIST_PASSWORD:?Set AUTH_SEED_RECEPTIONIST_PASSWORD in the PROD GitHub environment}"

secret_name=foraf-date-prod/staff-seed
umask 077
secret_file=$(mktemp)
error_file=$(mktemp)
trap 'rm -f -- "$secret_file" "$error_file"' EXIT
jq -nc 'env | {AUTH_SEED_ADMIN_USERNAME, AUTH_SEED_ADMIN_PASSWORD, AUTH_SEED_RECEPTIONIST_USERNAME, AUTH_SEED_RECEPTIONIST_PASSWORD, AUTH_SEED_OPHTHALMOLOGIST_USERNAME, AUTH_SEED_OPHTHALMOLOGIST_PASSWORD, AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME, AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD}' > "$secret_file"

if arn=$(aws secretsmanager describe-secret --secret-id "$secret_name" --query ARN --output text 2>"$error_file"); then
    current=$(aws secretsmanager get-secret-value --secret-id "$arn" --query SecretString --output text)
    if ! jq -e --slurpfile desired "$secret_file" '. == $desired[0]' <<< "$current" >/dev/null; then
        aws secretsmanager put-secret-value --secret-id "$arn" --secret-string "file://$secret_file" >/dev/null
    fi
elif grep -q 'ResourceNotFoundException' "$error_file"; then
    arn=$(aws secretsmanager create-secret --name "$secret_name" --secret-string "file://$secret_file" --query ARN --output text)
else
    cat "$error_file" >&2
    exit 1
fi

printf 'TF_VAR_auth_staff_seed_secret_arn=%s\n' "$arn" >> "$GITHUB_ENV"
