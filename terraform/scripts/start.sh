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

plan_args=()
bootstrap=false
state_list="$(terraform state list 2>/dev/null || true)"
plan_file="qa-$$.tfplan"
bootstrap_file=".bootstrap-$$.tfvars"
if [[ -z "${state_list//$'\r'/}" ]]; then
    bootstrap=true
    printf '%s\n' 'Empty QA state: bootstrapping network, RDS, ECR, and frontend bucket without backend images.'
    printf '%s\n' 'After it finishes, build and push each image with: bash terraform/scripts/images.sh <service> <tag> --write-tfvars'
    printf '%s\n' 'For example: ms-auth qa-v1 and ms-patients qa-v2'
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
    check_qa_vpc
    terraform apply "${plan_args[@]}" "$plan_file"
    terraform output
    if [[ "$bootstrap" == true ]]; then
        printf '%s\n' 'Bootstrap applied. Build and push each image with: bash terraform/scripts/images.sh <service> <tag> --write-tfvars'
    fi
else
    printf '%s\n' 'QA plan was not applied.'
fi
