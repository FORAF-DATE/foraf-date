#!/usr/bin/env bash

set -euo pipefail

export AWS_PROFILE=default

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

if ! aws ec2 describe-availability-zones --profile "$AWS_PROFILE" --region us-east-1 --no-cli-pager >/dev/null; then
    printf '%s\n' 'AWS CLI could not query us-east-1. If your Learner Lab session ended, click Start Lab and refresh [default] from AWS Details > AWS CLI, then rerun this script.' >&2
    exit 1
fi

terraform init
terraform destroy -var="backend_image_tags=null" -var="backend_image_tag=null" -var="n8n_enabled=false"
