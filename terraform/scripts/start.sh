#!/usr/bin/env bash

set -euo pipefail

export AWS_PROFILE=default

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../environments/qa"

if ! aws ec2 describe-availability-zones --profile "$AWS_PROFILE" --region us-east-1 --no-cli-pager >/dev/null; then
    printf '%s\n' 'AWS CLI could not query us-east-1. If your Learner Lab session ended, click Start Lab and refresh [default] from AWS Details > AWS CLI, then rerun this script.' >&2
    exit 1
fi

terraform init
terraform validate

check_qa_vpc() {
    local existing_vpcs managed_address

    if ! existing_vpcs=$(aws ec2 describe-vpcs --profile "$AWS_PROFILE" --region us-east-1 \
        --filters 'Name=tag:Name,Values=foraf-date-qa' \
        --query "join(',', Vpcs[].VpcId)" --output text --no-cli-pager); then
        printf '%s\n' 'Could not verify existing QA VPCs. Deployment stopped.' >&2
        return 1
    fi

    existing_vpcs=${existing_vpcs//$'\r'/}
    case "$existing_vpcs" in
        '') return 0 ;;
        *,*)
            printf 'Multiple QA VPCs already exist: %s. Deployment stopped.\n' "$existing_vpcs" >&2
            return 1
            ;;
    esac

    if managed_address=$(terraform state list "-id=$existing_vpcs"); then
        case "${managed_address//$'\r'/}" in
            aws_vpc.qa|module.network.aws_vpc.qa) return 0 ;;
        esac
    fi

    printf 'QA VPC %s already exists outside the current Terraform state. Deployment stopped.\n' "$existing_vpcs" >&2
    return 1
}

check_qa_vpc

plan_file="qa-$$.tfplan"
trap 'rm -f -- "$plan_file"' EXIT
terraform plan "-out=$plan_file"

if read -r -p 'Type yes to apply this QA plan: ' confirmation && [[ "$confirmation" == yes ]]; then
    check_qa_vpc
    terraform apply "$plan_file"
    terraform output
else
    printf '%s\n' 'QA plan was not applied.'
fi
