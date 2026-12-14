#!/usr/bin/env bash
# Replaces the backend instances that run an older launch template version than their Auto Scaling group.
# Terraform runs it (terraform_data.replace_outdated_instances) when a launch template version changes.
# The lab role may not call autoscaling:StartInstanceRefresh, so each outdated instance is terminated and
# the group launches its replacement. A service is unavailable until the new instance is healthy.

set -euo pipefail

export AWS_PAGER=""
region="${AWS_REGION:-us-east-1}"
timeout_seconds="${REPLACE_TIMEOUT_SECONDS:-900}"

query() {
    aws "$@" --region "$region" --output text | tr -d '\r'
}

group_query() {
    query autoscaling describe-auto-scaling-groups --auto-scaling-group-names "$1" --query "$2"
}

groups="$(query autoscaling describe-auto-scaling-groups \
    --query "AutoScalingGroups[?starts_with(AutoScalingGroupName, 'foraf-date-prod-')].AutoScalingGroupName")"

replaced=()
for group in $groups; do
    latest="$(group_query "$group" 'AutoScalingGroups[0].LaunchTemplate.Version')"
    outdated="$(group_query "$group" "AutoScalingGroups[0].Instances[?LaunchTemplate.Version!='$latest' && LifecycleState=='InService'].InstanceId")"
    if [[ -z "$outdated" || "$outdated" == None ]]; then
        printf '%s already runs launch template version %s.\n' "$group" "$latest"
        continue
    fi
    for instance in $outdated; do
        printf 'Replacing %s in %s (launch template version %s).\n' "$instance" "$group" "$latest"
        aws ec2 terminate-instances --region "$region" --instance-ids "$instance" >/dev/null
    done
    replaced+=("$group")
done

deadline=$((SECONDS + timeout_seconds))
for group in "${replaced[@]}"; do
    latest="$(group_query "$group" 'AutoScalingGroups[0].LaunchTemplate.Version')"
    target_group="$(group_query "$group" 'AutoScalingGroups[0].TargetGroupARNs[0]')"
    while true; do
        instance="$(group_query "$group" "AutoScalingGroups[0].Instances[?LaunchTemplate.Version=='$latest' && LifecycleState=='InService'].InstanceId | [0]")"
        state=none
        if [[ -n "$instance" && "$instance" != None ]]; then
            state="$(query elbv2 describe-target-health --target-group-arn "$target_group" \
                --targets "Id=$instance" --query 'TargetHealthDescriptions[0].TargetHealth.State')"
        fi
        if [[ "$state" == healthy ]]; then
            printf '%s is healthy with %s.\n' "$group" "$instance"
            break
        fi
        if ((SECONDS >= deadline)); then
            printf 'Timed out waiting for the new instance of %s (target state: %s).\n' "$group" "$state" >&2
            exit 1
        fi
        sleep 15
    done
done
