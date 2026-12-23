#!/usr/bin/env bash
# Run by the deployment workflow after the AWS session secrets are available.
# Reads the account of those credentials and exports the values that depend on it to later steps:
#   TF_VAR_aws_account_id, TF_STATE_BUCKET and TF_VAR_frontend_bucket_name.
# S3 bucket names are global, so both buckets include the account id and a new lab account never collides
# with the buckets of a previous one.

set -euo pipefail

: "${AWS_ACCESS_KEY_ID:?Set AWS_ACCESS_KEY_ID in the QA GitHub environment}"
: "${AWS_SECRET_ACCESS_KEY:?Set AWS_SECRET_ACCESS_KEY in the QA GitHub environment}"
: "${AWS_SESSION_TOKEN:?Set AWS_SESSION_TOKEN in the QA GitHub environment}"
: "${GITHUB_ENV:?This script appends to the GitHub Actions environment file}"

# The naming rule lives in lab-env.sh so the local scripts use the same names.
# shellcheck source=lab-env.sh
source "$(dirname -- "${BASH_SOURCE[0]}")/lab-env.sh"

{
  printf 'TF_VAR_aws_account_id=%s\n' "$TF_VAR_aws_account_id"
  printf 'TF_STATE_BUCKET=%s\n' "$TF_STATE_BUCKET"
  printf 'TF_VAR_frontend_bucket_name=%s\n' "$TF_VAR_frontend_bucket_name"
} >> "$GITHUB_ENV"
