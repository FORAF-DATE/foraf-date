#!/usr/bin/env bash

set -euo pipefail

export AWS_PROFILE="${AWS_PROFILE:-default}"
AWS_REGION="${AWS_REGION:-us-east-1}"

if ! command -v aws >/dev/null 2>&1; then
    printf '%s\n' 'AWS CLI was not found. Install it and retry.' >&2
    exit 1
fi

account_id=$(aws sts get-caller-identity \
    --profile "$AWS_PROFILE" \
    --region "$AWS_REGION" \
    --query Account \
    --output text \
    --no-cli-pager)
FRONTEND_BUCKET_NAME="${FRONTEND_BUCKET_NAME:-foraf-date-qa-$account_id}"

printf 'AWS account: %s\nBucket: %s\nRegion: %s\n' "$account_id" "$FRONTEND_BUCKET_NAME" "$AWS_REGION"
printf '%s\n' 'Preview of objects that will be deleted:'
aws s3 rm "s3://${FRONTEND_BUCKET_NAME}/" \
    --recursive \
    --dryrun \
    --profile "$AWS_PROFILE" \
    --region "$AWS_REGION" \
    --no-cli-pager

if ! read -r -p "Type '$FRONTEND_BUCKET_NAME' to permanently delete all its objects (the bucket will remain): " confirmation; then
    printf '%s\n' 'No confirmation received; nothing was deleted.'
    exit 1
fi

if [[ "$confirmation" != "$FRONTEND_BUCKET_NAME" ]]; then
    printf '%s\n' 'Confirmation did not match; nothing was deleted.'
    exit 1
fi

aws s3 rm "s3://${FRONTEND_BUCKET_NAME}/" \
    --recursive \
    --profile "$AWS_PROFILE" \
    --region "$AWS_REGION" \
    --no-cli-pager

printf 'All objects were removed from s3://%s/. The bucket was not deleted.\n' "$FRONTEND_BUCKET_NAME"
