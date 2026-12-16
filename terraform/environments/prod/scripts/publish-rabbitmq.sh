#!/usr/bin/env bash
# Copies the official RabbitMQ image into ECR: the private production instances have no internet access.
# Usage: bash terraform/environments/prod/scripts/publish-rabbitmq.sh TAG
set -euo pipefail

tag="${1:?Pass the RabbitMQ image tag, e.g. 3.13-alpine}"
region="${AWS_REGION:-us-east-1}"
repository=foraf-date-prod-rabbitmq

if aws ecr describe-images --region "$region" --repository-name "$repository" \
    --image-ids "imageTag=$tag" >/dev/null 2>&1; then
    printf 'Reusing %s:%s\n' "$repository" "$tag"
    exit 0
fi

account_id="$(aws sts get-caller-identity --region "$region" --query Account --output text)"
registry="${account_id//$'\r'/}.dkr.ecr.${region}.amazonaws.com"

aws ecr get-login-password --region "$region" |
    docker login --username AWS --password-stdin "$registry"

docker pull --platform linux/amd64 "rabbitmq:$tag"
docker tag "rabbitmq:$tag" "$registry/$repository:$tag"
docker push "$registry/$repository:$tag"
