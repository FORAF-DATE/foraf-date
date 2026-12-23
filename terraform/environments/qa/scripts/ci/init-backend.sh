#!/usr/bin/env bash
# Connects Terraform to the remote state of QA, which lives in an S3 bucket.
#
#   bash scripts/ci/init-backend.sh
#
# Used by the deploy workflow and by the local scripts (local/start.sh and local/destroy.sh),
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

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.."

region="${AWS_REGION:-us-east-1}"

# The deploy workflow already exports TF_STATE_BUCKET (resolve-names.sh).
# Local runs do not, so work it out here from the current credentials.
if [[ -z "${TF_STATE_BUCKET:-}" ]]; then
    # shellcheck source=lab-env.sh
    source scripts/ci/lab-env.sh
fi

# Created private and encrypted the first time; left as it is if it already exists.
bash scripts/ci/ensure-bucket.sh "$TF_STATE_BUCKET" --private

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
