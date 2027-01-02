#!/usr/bin/env bash
# Finds what did not come back after the lab was switched off, and brings up what it can.
#
#   bash terraform/environments/qa/scripts/local/recover.sh
#
# It checks databases, Redis, the directory, the network, the EC2 instances and their containers,
# the backend services, the receipt PDF function and, last, the website and the API from outside.
# It changes nothing until you type yes. First it repairs what a single AWS call can repair and checks
# again; if something is still wrong it offers to redeploy QA, which needs the GitHub CLI signed in.
# It exits with 1 while something is still wrong.

set -euo pipefail

export AWS_PROFILE=default
export AWS_REGION=us-east-1
export AWS_PAGER=''

self="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)/recover.sh"

name='foraf-date-qa'
cluster="$name-fargate"
receipts="$name-receipt-pdf"

if ! account="$(aws sts get-caller-identity --query Account --output text)"; then
    printf '%s\n' 'AWS rejected the credentials. Start the lab, refresh [default] from AWS Details > AWS CLI and rerun this script.' >&2
    exit 1
fi
account="${account%$'\r'}"

# One value per line. The AWS CLI on Windows ends its lines with a carriage return.
query() { aws "$@" --output text | tr -d '\r' | tr '\t' '\n' | sed '/^None$/d;/^$/d'; }

fixes=()    # "kind target" lines this script can repair
problems=() # what only a deployment, or a person, can repair

# GitHub gets the credentials of this lab, then repeats the last deployment of QA: Terraform recreates
# what is missing. The values travel on standard input, never as arguments.
redeploy() {
    local run secret
    printf '\n%s\n' 'A redeploy copies your [default] AWS credentials to the QA secrets of GitHub and reruns the last QA deployment.'
    read -r -p 'Type deploy to do it: ' confirmation || true
    [[ "${confirmation:-}" == deploy ]] || { printf '%s\n' 'Nothing was deployed.'; return; }
    cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
    run="$(gh run list --workflow promotion.yml --branch QA --event push --limit 1 \
        --json databaseId --jq '.[0].databaseId' | tr -d '\r')"
    for secret in AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN; do
        aws configure get "${secret,,}" | tr -d '\r\n' | gh secret set "$secret" --env QA
    done
    gh run rerun "$run"
    printf 'Deployment started (30 to 90 minutes). Follow it with: gh run watch %s\n' "$run"
}

printf '%s\n' 'Checking QA...'

databases="$(query rds describe-db-instances \
    --query "DBInstances[?starts_with(DBInstanceIdentifier, '$name-')].[DBInstanceIdentifier,DBInstanceStatus]" | paste -d' ' - -)"
[[ -n "$databases" ]] || problems+=('there is no database')
while read -r id status; do
    case "$status" in
        '' | available | backing-up) ;;
        stopped) fixes+=("database $id") ;;
        *) problems+=("database $id is $status") ;;
    esac
done <<< "$databases"

status="$(query elasticache describe-cache-clusters \
    --query "CacheClusters[?starts_with(CacheClusterId, '$name-')].CacheClusterStatus")"
[[ "$status" == available ]] || problems+=("Redis is ${status:-missing}")

# The directory is optional.
directories="$(query ds describe-directories --query 'DirectoryDescriptions[].Stage')"
for status in $directories; do
    [[ "$status" == Active ]] || problems+=("the directory is $status")
done

status="$(query ec2 describe-nat-gateways --filter "Name=tag:Name,Values=$name-nat" \
    Name=state,Values=pending,available,failed --query 'NatGateways[].State')"
[[ "$status" == available ]] || problems+=("the NAT gateway is ${status:-missing}")

instances="$(query ec2 describe-instances --filters "Name=tag:Name,Values=$name*" \
    Name=instance-state-name,Values=pending,running,stopping,stopped \
    --query "Reservations[].Instances[].[InstanceId,State.Name,Tags[?Key=='Name']|[0].Value]" | paste -d' ' - - -)"
[[ -n "$instances" ]] || problems+=('there is no EC2 instance')
impaired="$(query ec2 describe-instance-status \
    --filters Name=instance-status.status,Values=impaired --query 'InstanceStatuses[].InstanceId')"
online="$(query ssm describe-instance-information \
    --query "InstanceInformationList[?PingStatus=='Online'].InstanceId")"

# Docker restarts these by itself, but a container that failed to start leaves its instance looking healthy.
# Prints 1 when it runs, 0 when it does not, and nothing when it could not be asked.
container_state() {
    local command_id
    command_id="$(query ssm send-command --instance-ids "$1" --document-name AWS-RunShellScript \
        --parameters "{\"commands\":[\"docker ps -q --filter name=^$2\$ | wc -l\"]}" --query Command.CommandId)" || return 0
    aws ssm wait command-executed --command-id "$command_id" --instance-id "$1" 2>/dev/null || return 0
    query ssm get-command-invocation --command-id "$command_id" --instance-id "$1" --query StandardOutputContent
}

while read -r id state tag; do
    case "$state" in
        '') continue ;;
        stopped) fixes+=("instance $id $tag"); continue ;;
        running) ;;
        *) problems+=("instance $tag is $state"); continue ;;
    esac
    if grep -qx "$id" <<< "$impaired"; then
        fixes+=("reboot $id $tag")
        continue
    fi
    case "$tag" in
        *-rabbitmq) container=rabbitmq ;;
        *-kafka) container=kafka ;;
        *-n8n-ec2) container=n8n ;;
        *) continue ;;
    esac
    running=''
    if grep -qx "$id" <<< "$online"; then
        running="$(container_state "$id" "$container")"
    fi
    case "${running// /}" in
        1) ;;
        0) fixes+=("container $id $container") ;;
        *) printf '  note: the %s container could not be checked (SSM on %s)\n' "$container" "$tag" ;;
    esac
done <<< "$instances"

service_arns="$(query ecs list-services --cluster "$cluster" --query serviceArns 2>/dev/null)" || service_arns=''
[[ -n "$service_arns" ]] || problems+=('there is no backend service')
for arn in $service_arns; do
    service="${arn##*/}"
    read -r desired running <<< "$(query ecs describe-services --cluster "$cluster" --services "$service" \
        --query 'services[0].[desiredCount,runningCount]' | paste -sd' ' -)"
    if ((desired == 0 || running < desired)); then
        fixes+=("service $service $desired $running")
    fi
done

groups="$(query elbv2 describe-target-groups \
    --query "TargetGroups[?starts_with(TargetGroupName, '$name-')].TargetGroupArn")"
[[ -n "$groups" ]] || problems+=('there is no target group')
for arn in $groups; do
    healthy="$(query elbv2 describe-target-health --target-group-arn "$arn" \
        --query "length(TargetHealthDescriptions[?TargetHealth.State=='healthy'])")"
    group="${arn#*targetgroup/}"
    [[ "$healthy" != 0 ]] || problems+=("no healthy target in ${group%/*}")
done

mapping="$(query lambda list-event-source-mappings --function-name "$receipts" \
    --query 'EventSourceMappings[0].[UUID,State]' | paste -sd' ' -)"
case "$mapping" in
    '') problems+=('the receipt PDF trigger does not exist') ;;
    *' Enabled' | *' Enabling') ;;
    *) fixes+=("trigger ${mapping% *}") ;;
esac
for function in "$receipts" "$name-directory-notice"; do
    # The directory notice function is optional; the receipt one is not.
    if ! reserved="$(query lambda get-function-concurrency --function-name "$function" \
        --query ReservedConcurrentExecutions 2>/dev/null)"; then
        [[ "$function" != "$receipts" ]] || problems+=("the function $function does not exist")
    elif [[ "$reserved" == 0 ]]; then
        problems+=("the function $function is throttled to 0")
    fi
done
notified="$(query s3api get-bucket-notification-configuration --bucket "$name-receipts-$account" \
    --query 'QueueConfigurations[].QueueArn' 2>/dev/null)" || notified=''
[[ -n "$notified" ]] || problems+=('the receipts bucket does not notify the PDF queue')
failed="$(query sqs get-queue-attributes --queue-url "https://sqs.$AWS_REGION.amazonaws.com/$account/$receipts-dead" \
    --attribute-names ApproximateNumberOfMessages --query Attributes.ApproximateNumberOfMessages 2>/dev/null)" || failed=''
if [[ -z "$failed" ]]; then
    problems+=('the dead-letter queue of the receipt PDFs does not exist')
elif [[ "$failed" != 0 ]]; then
    problems+=("$failed receipt PDF(s) failed and wait in the dead-letter queue")
fi

# What a user sees, whatever the cause.
api="$(query apigateway get-rest-apis --query "items[?name=='$name-api'].id")"
if [[ -z "$api" ]]; then
    problems+=('the API Gateway does not exist')
else
    url="https://$api.execute-api.$AWS_REGION.amazonaws.com/qa"
    # The same answers scripts/ci/verify-qa.sh expects: 401 proves the route reaches its service.
    for check in '200 /' '200 /api/v1/specialties' '401 /api/auth/patients/me' '401 /api/patients/me' \
        '401 /api/v1/medical-professionals/specialists' '401 /api/v1/catalog/price' \
        '401 /api/v1/appointments/me' '401 /api/v1/payments/me' '401 /api/v1/records/me' '401 /api/v1/orders/me'; do
        code="$(curl --silent --output /dev/null --max-time 20 --write-out '%{http_code}' "$url${check#* }")" || true
        [[ "$code" == "${check% *}" ]] || problems+=("$url${check#* } answers $code instead of ${check% *}")
    done
fi

if ((${#problems[@]})); then
    printf '\n%s\n' 'Needs attention (this script does not repair these):'
    printf '  %s\n' "${problems[@]}"
fi
if ((!${#fixes[@]})); then
    if ((${#problems[@]})); then
        redeploy
        exit 1
    fi
    printf '%s\n' 'Everything is up. Nothing to do.'
    exit 0
fi

printf '\n%s\n' 'Can be repaired:'
printf '  %s\n' "${fixes[@]}"
read -r -p 'Type yes to repair them: ' confirmation || true
if [[ "${confirmation:-}" != yes ]]; then
    printf '%s\n' 'Nothing was changed.'
    exit 1
fi

# The order of the list is the order of the dependencies: databases, instances, services, trigger.
for fix in "${fixes[@]}"; do
    read -r kind target extra _ <<< "$fix"
    printf 'Repairing %s %s...\n' "$kind" "$target"
    case "$kind" in
        database)
            aws rds start-db-instance --db-instance-identifier "$target" >/dev/null
            aws rds wait db-instance-available --db-instance-identifier "$target"
            ;;
        instance)
            aws ec2 start-instances --instance-ids "$target" >/dev/null
            aws ec2 wait instance-running --instance-ids "$target"
            ;;
        reboot) aws ec2 reboot-instances --instance-ids "$target" >/dev/null ;;
        container)
            aws ssm send-command --instance-ids "$target" --document-name AWS-RunShellScript \
                --parameters "commands=docker start $extra" >/dev/null
            ;;
        service)
            count=()
            if [[ "$extra" == 0 ]]; then
                # The same task counts fargate.tf declares.
                case "$target" in
                    *ms-appointments* | *ms-payments*) count=(--desired-count 1) ;;
                    *) count=(--desired-count 2) ;;
                esac
            fi
            aws ecs update-service --cluster "$cluster" --service "$target" --force-new-deployment "${count[@]}" >/dev/null
            ;;
        trigger) aws lambda update-event-source-mapping --uuid "$target" --enabled >/dev/null ;;
    esac
done

# One second look: what is still wrong after the repairs goes to the redeploy.
if [[ -n "${RECHECK:-}" ]]; then
    printf '%s\n' 'Something is still wrong after the repairs.'
    redeploy
    exit 1
fi
printf '%s\n' 'Repaired. Checking again in 3 minutes, while the services start...'
sleep 180
RECHECK=1 exec bash "$self"
