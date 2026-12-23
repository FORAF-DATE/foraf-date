#!/usr/bin/env bash

set -euo pipefail

check_qa_vpc() {
    local existing_vpcs managed_address

    if ! existing_vpcs=$(aws ec2 describe-vpcs --region "${AWS_REGION:-us-east-1}" \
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
