#!/usr/bin/env bash
# Connects Terraform to the remote state of QA, which lives in an S3 bucket.
#
#   bash scripts/init-backend.sh
#
# Used by the deploy workflow and by the local scripts (start.sh and destroy.sh),
# so the CI and your own computer always read and write the SAME state.
#
# Why it matters: the Terraform files do not declare a backend, so a plain
# `terraform init` on your computer would use a local state file that knows
# nothing about what the CI created. A local `terraform destroy` would then
# destroy nothing, leave the real resources running and make the next CI deploy
# stop with "QA VPC already exists outside the current Terraform state".
#
# What it does, in order:
#   1. Works out the state bucket of the current AWS account (see lab-env.sh).
#   2. Creates that bucket if it does not exist yet (first run in a new account).
#   3. Makes sure the bucket is private, encrypted and versioned, so an old
#      version of the state can be recovered if it is overwritten by mistake.
#   4. Writes ci_backend.tf, an empty `backend "s3" {}` block (git ignores it).
#   5. Runs `terraform init -reconfigure` against the bucket. -reconfigure drops
#      whatever backend a previous run left in .terraform (for example the bucket
#      of an old lab account) without trying to migrate its state.
#
# The bucket is not managed by Terraform on purpose: it must exist before
# Terraform can store its state, and it must survive `terraform destroy`.

set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

region="${AWS_REGION:-us-east-1}"

# The deploy workflow already exports TF_STATE_BUCKET (resolve-names.sh).
# Local runs do not, so work it out here from the current credentials.
if [[ -z "${TF_STATE_BUCKET:-}" ]]; then
    # shellcheck source=lab-env.sh
    source scripts/lab-env.sh
fi

if aws s3api head-bucket --bucket "$TF_STATE_BUCKET" --region "$region" 2>/dev/null; then
    echo "State bucket exists: $TF_STATE_BUCKET"
else
    echo "Creating state bucket: $TF_STATE_BUCKET"
    # us-east-1 is the only region that rejects an explicit LocationConstraint.
    if [[ "$region" == "us-east-1" ]]; then
        aws s3api create-bucket --bucket "$TF_STATE_BUCKET" --region "$region"
    else
        aws s3api create-bucket --bucket "$TF_STATE_BUCKET" --region "$region" \
            --create-bucket-configuration LocationConstraint="$region"
    fi
    aws s3api put-public-access-block --bucket "$TF_STATE_BUCKET" \
        --public-access-block-configuration BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
    aws s3api put-bucket-encryption --bucket "$TF_STATE_BUCKET" \
        --server-side-encryption-configuration '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
fi

# Checked on every run, not only on creation, so a bucket created by hand
# without versioning is fixed too.
if [[ "$(aws s3api get-bucket-versioning --bucket "$TF_STATE_BUCKET" --query Status --output text)" != Enabled ]]; then
    aws s3api put-bucket-versioning --bucket "$TF_STATE_BUCKET" --versioning-configuration Status=Enabled
fi

printf 'terraform {\n  backend "s3" {}\n}\n' > ci_backend.tf

# use_lockfile keeps two runs (for example the CI and you) from writing the
# state at the same time, using a lock object in the same bucket.
terraform init -input=false -reconfigure \
    -backend-config="bucket=$TF_STATE_BUCKET" \
    -backend-config="key=foraf-date/qa/terraform.tfstate" \
    -backend-config="region=$region" \
    -backend-config="use_lockfile=true"
