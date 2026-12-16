#!/usr/bin/env bash
# Brings stopped or impaired QA instances back before a deployment verifies them, so one run is enough.
# - RabbitMQ, the web server and n8n are single instances: a stopped one is started.
# - A backend instance whose EC2 checks are impaired is marked unhealthy so its Auto Scaling group
#   replaces it. Target group health is not used: a failure of Redis, RabbitMQ or a database makes
#   every backend unhealthy and replacing them would only loop.
# Healthy and running instances are never touched. The script stops with the instance names when an
# action is denied, so the deployment fails with a clear message instead of timing out later.

set -euo pipefail

export AWS_PAGER=""
region="${AWS_REGION:-us-east-1}"
prefix="${QA_NAME_PREFIX:-foraf-date-qa}"

query() {
    aws "$@" --region "$region" --output text | tr -d '\r'
}

failed=()

for name in "$prefix-rabbitmq" "$prefix-frontend-ec2" "$prefix-n8n-ec2"; do
    instance="$(query ec2 describe-instances \
        --filters "Name=tag:Name,Values=$name" "Name=instance-state-name,Values=pending,running,stopping,stopped" \
        --query 'Reservations[0].Instances[0].[InstanceId,State.Name]')"
    if [[ -z "$instance" || "$instance" == None ]]; then
        continue
    fi
    read -r instance_id state <<< "$instance"
    case "$state" in
        stopped)
            printf 'Starting %s (%s), which is stopped.\n' "$name" "$instance_id"
            if aws ec2 start-instances --region "$region" --instance-ids "$instance_id" >/dev/null; then
                aws ec2 wait instance-running --region "$region" --instance-ids "$instance_id" || failed+=("$name")
            else
                failed+=("$name")
            fi
            ;;
        stopping)
            printf 'Waiting for %s (%s) to stop before starting it.\n' "$name" "$instance_id"
            aws ec2 wait instance-stopped --region "$region" --instance-ids "$instance_id"
            aws ec2 start-instances --region "$region" --instance-ids "$instance_id" >/dev/null || failed+=("$name")
            ;;
        *)
            printf '%s (%s) is %s.\n' "$name" "$instance_id" "$state"
            ;;
    esac
done

groups="$(query autoscaling describe-auto-scaling-groups \
    --query "AutoScalingGroups[?starts_with(AutoScalingGroupName, '$prefix-')].AutoScalingGroupName")"
for group in $groups; do
    instances="$(query autoscaling describe-auto-scaling-groups --auto-scaling-group-names "$group" \
        --query "AutoScalingGroups[0].Instances[?LifecycleState=='InService' && HealthStatus=='Healthy'].InstanceId")"
    for instance_id in $instances; do
        checks="$(query ec2 describe-instance-status --instance-ids "$instance_id" \
            --query 'InstanceStatuses[0].[SystemStatus.Status,InstanceStatus.Status]')"
        if [[ "$checks" == *impaired* ]]; then
            printf 'Replacing %s in %s: its EC2 status checks are impaired (%s).\n' "$instance_id" "$group" "$checks"
            aws autoscaling set-instance-health --region "$region" --instance-id "$instance_id" \
                --health-status Unhealthy >/dev/null || failed+=("$group/$instance_id")
        fi
    done
done

if ((${#failed[@]} > 0)); then
    printf '::error::Could not recover: %s\n' "${failed[*]}" >&2
    exit 1
fi
echo "No instance needed recovery, or every one was recovered."
