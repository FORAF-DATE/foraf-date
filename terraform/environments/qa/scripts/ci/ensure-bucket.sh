#!/usr/bin/env bash
# Creates an S3 bucket if it does not exist yet. Running it again changes nothing.
#
#   bash scripts/ci/ensure-bucket.sh BUCKET [--private]
#
#   --private  when the bucket is created, also block all public access and turn
#              on default encryption. Used for the Terraform state bucket. The
#              frontend buckets are not created with it because Terraform sets
#              their access rules (the public downloads need a bucket policy).
#
# Why a script and not an aws_s3_bucket resource: the account policy of the lab
# denies s3:GetBucketObjectLockConfiguration, which Terraform calls to read an
# aws_s3_bucket, so the plan fails. The frontend module creates its buckets with
# the AWS CLI instead, and only when Terraform creates or replaces them. If the
# state remembers a bucket that is gone (a destroy that failed halfway, a lab that
# was reset), the next apply would fail with NoSuchBucket. Calling this script
# before the apply recreates the missing bucket and avoids that.
#
# Bucket names are global, so the same function is used for every bucket of QA:
# the state bucket, the frontend bucket and the private artifact bucket.

set -euo pipefail

bucket="${1:?Usage: ensure-bucket.sh BUCKET [--private]}"
private="${2:-}"
region="${AWS_REGION:-us-east-1}"

if aws s3api head-bucket --bucket "$bucket" --region "$region" >/dev/null 2>&1; then
    printf 'S3 bucket exists: %s\n' "$bucket"
    exit 0
fi

printf 'Creating S3 bucket: %s\n' "$bucket"
# us-east-1 is the only region that rejects an explicit LocationConstraint.
if [[ "$region" == "us-east-1" ]]; then
    aws s3api create-bucket --bucket "$bucket" --region "$region" >/dev/null
else
    aws s3api create-bucket --bucket "$bucket" --region "$region" \
        --create-bucket-configuration LocationConstraint="$region" >/dev/null
fi

if [[ "$private" == "--private" ]]; then
    aws s3api put-public-access-block --bucket "$bucket" \
        --public-access-block-configuration BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
    aws s3api put-bucket-encryption --bucket "$bucket" \
        --server-side-encryption-configuration '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
fi
