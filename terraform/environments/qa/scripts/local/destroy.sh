#!/usr/bin/env bash
# Destroys the QA environment of the AWS account you are logged in to.
#
#   bash terraform/environments/qa/scripts/local/destroy.sh
#
# It destroys what the REMOTE state of this account lists: the same state the
# deploy workflow writes. Because of that, the next run of deploy-qa.yml starts
# from a clean account and works without manual cleanup.
#
# What survives a destroy on purpose (Terraform does not manage it):
#   - the state bucket itself, so the next deploy can reuse it;
#   - the JWT signing secret and its public-key parameter, so tokens keep the
#     same key between deployments;
#   - the staff seed secret.

set -euo pipefail

# The Learner Lab credentials are saved in the [default] profile.
export AWS_PROFILE=default

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.."

if ! aws ec2 describe-availability-zones --profile "$AWS_PROFILE" --region us-east-1 --no-cli-pager >/dev/null; then
    printf '%s\n' 'AWS CLI could not query us-east-1. If your Learner Lab session ended, click Start Lab and refresh [default] from AWS Details > AWS CLI, then rerun this script.' >&2
    exit 1
fi

# Account-scoped names (TF_VAR_aws_account_id, TF_STATE_BUCKET, ...), same as the CI.
# shellcheck source=../ci/lab-env.sh
source scripts/ci/lab-env.sh
printf 'AWS account: %s\nState bucket: %s\n' "$TF_VAR_aws_account_id" "$TF_STATE_BUCKET"

# Point Terraform at the remote state instead of a local state file.
bash scripts/ci/init-backend.sh

# An empty state means there is nothing for Terraform to destroy. Say it clearly:
# stopping here is better than asking for confirmation to destroy nothing, and it
# tells you when the credentials belong to an account where QA was never deployed.
resources=$(terraform state list | wc -l)
if [[ "$resources" -eq 0 ]]; then
    printf 'The remote state of account %s is empty: nothing to destroy.\n' "$TF_VAR_aws_account_id"
    printf '%s\n' 'If QA is running in AWS, check that these credentials belong to the account that deployed it.'
    exit 0
fi
printf 'Resources recorded in the remote state: %s\n' "$resources"

# The image tags, n8n and the native downloads are set to "off" so Terraform does not need ECR
# images, the n8n secrets or the installers to evaluate the configuration. The values go in a
# variable file, not in -var: on the command line, null for a string variable is the TEXT "null"
# (Terraform would look for an image tagged "null" in ECR), while in a file it is a real null.
# A variable file given with -var-file also takes priority over a local backend.auto.tfvars, so
# values left there by an old lab cannot interfere.
destroy_vars="$(mktemp)"
trap 'rm -f "$destroy_vars"' EXIT
cat > "$destroy_vars" <<'VARS'
backend_image_tags                = null
backend_image_tag                 = null
n8n_enabled                       = false
frontend_native_downloads_enabled = false
VARS

bash "$(dirname "${BASH_SOURCE[0]}")/../ci/build-receipt-pdf.sh"
terraform destroy -var-file="$destroy_vars"
