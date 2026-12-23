#!/usr/bin/env bash
# Source this file (do not run it) to learn which AWS account you are using and
# to export the three values that depend on it.
#
#   source scripts/ci/lab-env.sh
#
# Why it exists: S3 bucket names are global, so every bucket name includes the
# account id. A new Learner Lab account therefore never collides with the buckets
# of the previous one. The CI (resolve-names.sh) and the local scripts
# (start.sh, destroy.sh) must use exactly the same names, otherwise a local
# destroy would look at a different Terraform state than the one the CI wrote.
# This file is the single place where that naming rule lives.
#
# Exports:
#   TF_VAR_aws_account_id        account of the current credentials
#   TF_STATE_BUCKET              bucket that holds the Terraform state of QA
#   TF_VAR_frontend_bucket_name  public bucket of the QA frontend and downloads

account=$(aws sts get-caller-identity --query Account --output text)

export TF_VAR_aws_account_id="$account"
export TF_STATE_BUCKET="foraf-date-qa-tfstate-$account"
export TF_VAR_frontend_bucket_name="foraf-date-qa-$account"

unset account
