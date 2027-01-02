#!/usr/bin/env bash
# Checks that the QA deployment really works, once Terraform has applied it.
#
#   bash scripts/ci/verify-qa.sh        (run by the deploy workflow)
#
# What it checks, in order:
#   1. Every backend target group and the frontend one report healthy targets.
#      If one does not, it prints the target health (and the console output of
#      EC2 targets) so the cause is visible in the log.
#   2. The website and its static files answer over HTTPS.
#   3. The protected API routes answer 401 (not 404 or 502): that proves API
#      Gateway reaches each microservice and that authentication is enforced.
#   4. The public catalog route answers 200, and the session cookies are set safely.
#   5. The trigger of the receipt PDF function is enabled.
#
# Outputs, used by the packaging jobs that run after the deployment:
#   api_base_url, aws_account_id and aws_region, written to $GITHUB_OUTPUT.
# The URLs are also written to $GITHUB_STEP_SUMMARY.

set -euo pipefail

: "${QA_BACKEND_SERVICES:?JSON list of the backend services (set by the ECR step)}"
: "${TF_VAR_aws_account_id:?Run resolve-names.sh first}"
: "${AWS_REGION:?Set AWS_REGION}"
: "${GITHUB_OUTPUT:?This script writes its outputs to the GitHub Actions output file}"
: "${GITHUB_STEP_SUMMARY:?This script writes a summary to the GitHub Actions summary file}"

# Terraform outputs are read from the QA environment folder.
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd -- "$script_dir/../.."

# Waits until a target group has healthy targets. On failure it prints why, so the
# log shows the reason without opening the AWS console.
wait_for_target_group() {
  local name="$1"
  local group_arn="$2"

  echo "Waiting for $name target group to become healthy."
  if aws elbv2 wait target-in-service --target-group-arn "$group_arn"; then
    echo "$name target group is healthy."
    return 0
  fi

  echo "::error::$name target group did not become healthy. Current target health:"
  if ! aws elbv2 describe-target-health \
    --target-group-arn "$group_arn" \
    --query 'TargetHealthDescriptions[].{TargetId:Target.Id,Port:Target.Port,State:TargetHealth.State,Reason:TargetHealth.Reason,Description:TargetHealth.Description}' \
    --output table; then
    echo "::error::Unable to retrieve target health details for $name."
  fi
  # Fargate targets are IP addresses; only EC2 targets (i-...) have a console output.
  for instance_id in $(aws elbv2 describe-target-health \
    --target-group-arn "$group_arn" \
    --query 'TargetHealthDescriptions[?starts_with(Target.Id, `i-`)].Target.Id' \
    --output text 2>/dev/null || true); do
    echo "=== EC2 console output for $instance_id ==="
    aws ec2 get-console-output --instance-id "$instance_id" --latest --query 'Output' --output text 2>/dev/null || \
      aws ec2 get-console-output --instance-id "$instance_id" --query 'Output' --output text || true
  done
  return 1
}

# One target group per backend service, plus the frontend one when it exists.
groups=$(terraform output -json backend_target_groups)
while IFS= read -r service; do
  # jq on Windows ends its lines with a carriage return, which would break the lookup below.
  service=${service%$'\r'}
  group_arn=$(jq -er --arg service "$service" '.[$service]' <<< "$groups")
  wait_for_target_group "$service" "$group_arn"
done <<< "$(jq -er '.[]' <<< "$QA_BACKEND_SERVICES")"
frontend_group=$(terraform output -json frontend_target_group_arn | jq -r '. // empty')
frontend_group=${frontend_group%$'\r'}
if [[ -n "$frontend_group" ]]; then
  wait_for_target_group frontend "$frontend_group"
fi
site=$(terraform output -raw frontend_site_url)
api_base_url=$(terraform output -raw api_base_url)
# Native clients (Android, Desktop) refuse plain HTTP, so an HTTP URL here is a deployment error.
if [[ "$site" != https://* || "$api_base_url" != https://* ]]; then
  echo "::error::QA website and native client API URLs must use HTTPS."
  exit 1
fi
curl --fail --silent --show-error --location --proto-redir '=https' --retry 5 "${site%/}/" -o /dev/null
for asset in manifest.webmanifest sw.js; do
  curl --fail --silent --show-error --location --proto-redir '=https' --retry 5 "${site%/}/$asset" -o /dev/null
done
# A request with no session must be rejected with 401. A 404 or 502 would mean the route
# does not reach its microservice.
for path in /api/auth/patients/me /api/patients/me /api/v1/medical-professionals/specialists /api/v1/catalog/price /api/v1/appointments/me /api/v1/records/me /api/v1/orders/me; do
  status=$(curl --silent --show-error --retry 5 --output /dev/null --write-out '%{http_code}' "$api_base_url$path")
  if [[ "$status" != 401 ]]; then
    printf '::error::Expected HTTP 401 from API Gateway for %s, got %s\n' "$path" "$status"
    exit 1
  fi
done
# The paths the services use between themselves are not published.
status=$(curl --silent --show-error --retry 5 --output /dev/null --write-out '%{http_code}' "$api_base_url/internal/v1/patients/search?term=none")
if [[ "$status" != 404 ]]; then
  printf '::error::Expected HTTP 404 from API Gateway for /internal, got %s\n' "$status"
  exit 1
fi
# Reading the catalog is public, so a 200 proves the route reaches MS-Service-Catalog.
curl --fail --silent --show-error --retry 5 --output /dev/null "$api_base_url/api/v1/specialties"
python3 "$script_dir/session_cookies.py" "$site"
# Without this trigger every service looks healthy but no receipt gets its PDF.
trigger=$(aws lambda list-event-source-mappings --function-name foraf-date-qa-receipt-pdf \
  --query 'EventSourceMappings[0].State' --output text)
trigger=${trigger%$'\r'}
if [[ "$trigger" != Enabled && "$trigger" != Enabling ]]; then
  printf '::error::The receipt PDF trigger is not enabled (state: %s)\n' "$trigger"
  exit 1
fi
printf 'QA website: %s\nQA API: %s\n' "$site" "$api_base_url" >> "$GITHUB_STEP_SUMMARY"
{
  printf 'api_base_url=%s\n' "$api_base_url"
  printf 'aws_account_id=%s\n' "$TF_VAR_aws_account_id"
  printf 'aws_region=%s\n' "$AWS_REGION"
} >> "$GITHUB_OUTPUT"
