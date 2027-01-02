#!/usr/bin/env bash

set -euo pipefail

export AWS_PROFILE=default

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.."

if ! aws ec2 describe-availability-zones --profile "$AWS_PROFILE" --region us-east-1 --no-cli-pager >/dev/null; then
    printf '%s\n' 'AWS CLI could not query us-east-1. If your Learner Lab session ended, click Start Lab and refresh [default] from AWS Details > AWS CLI, then rerun this script.' >&2
    exit 1
fi

# Account-scoped names, same as the CI. Without them the account allowed by the
# AWS provider (TF_VAR_aws_account_id) would be empty.
# shellcheck source=../ci/lab-env.sh
source scripts/ci/lab-env.sh

# Use the remote state the deploy workflow also uses, not a local state file.
bash scripts/ci/init-backend.sh
bash scripts/ci/build-receipt-pdf.sh
bash scripts/ci/ensure-bucket.sh "foraf-date-qa-receipts-$(aws sts get-caller-identity --query Account --output text)" --private
terraform validate

AWS_REGION=us-east-1 bash scripts/ci/check-qa-vpc.sh

plan_args=()
bootstrap=false
state_list="$(terraform state list 2>/dev/null || true)"
plan_file="qa-$$.tfplan"
bootstrap_file=".bootstrap-$$.tfvars"
if [[ -z "${state_list//$'\r'/}" ]]; then
    bootstrap=true
    printf '%s\n' 'Empty QA state: bootstrapping network, RDS, ECR, and frontend bucket without backend images.'
    printf '%s\n' 'After it finishes, build and push each image with: bash terraform/environments/qa/scripts/ci/images.sh <service> <tag> --write-tfvars'
    printf '%s\n' 'One per service: ms-auth, ms-patients, ms-medical-professionals, ms-service-catalog, ms-appointments, ms-payments, ms-medical-records and ms-clinical-orders, e.g. ms-auth qa-v1'
    printf '%s\n' 'Also copy the broker images with scripts/ci/publish-broker-image.sh: rabbitmq foraf-date-qa-rabbitmq 3.13-management-alpine and apache/kafka foraf-date-qa-kafka 3.9.1'
    cat > "$bootstrap_file" <<'EOF'
backend_image_tags = null
backend_image_tag  = null
n8n_enabled        = false
EOF
    plan_args=("-var-file=$bootstrap_file")
fi

trap 'rm -f -- "$plan_file" "$bootstrap_file"' EXIT
terraform plan "${plan_args[@]}" "-out=$plan_file"

if read -r -p 'Type yes to apply this QA plan: ' confirmation && [[ "$confirmation" == yes ]]; then
    AWS_REGION=us-east-1 bash scripts/ci/check-qa-vpc.sh
    terraform apply "${plan_args[@]}" "$plan_file"
    terraform output
    if [[ "$bootstrap" == true ]]; then
        printf '%s\n' 'Bootstrap applied. Build and push each image with: bash terraform/environments/qa/scripts/ci/images.sh <service> <tag> --write-tfvars'
    fi
else
    printf '%s\n' 'QA plan was not applied.'
fi
