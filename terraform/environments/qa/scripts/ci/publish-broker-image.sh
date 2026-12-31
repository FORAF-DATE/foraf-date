#!/usr/bin/env bash
# Copies an official broker image (RabbitMQ or Kafka) into ECR: the private QA instances have no internet access.
# Usage: bash terraform/environments/qa/scripts/ci/publish-broker-image.sh SOURCE_IMAGE REPOSITORY TAG
set -euo pipefail

usage='Pass the source image, the ECR repository and the tag, e.g. rabbitmq foraf-date-qa-rabbitmq 3.13-management-alpine'
source_image="${1:?$usage}"
repository="${2:?$usage}"
tag="${3:?$usage}"
region="${AWS_REGION:-us-east-1}"

if aws ecr describe-images --region "$region" --repository-name "$repository" \
    --image-ids "imageTag=$tag" >/dev/null 2>&1; then
    printf 'Reusing %s:%s\n' "$repository" "$tag"
    exit 0
fi

account_id="$(aws sts get-caller-identity --region "$region" --query Account --output text)"
registry="${account_id//$'\r'/}.dkr.ecr.${region}.amazonaws.com"

aws ecr get-login-password --region "$region" |
    docker login --username AWS --password-stdin "$registry"

docker pull --platform linux/amd64 "$source_image:$tag"
docker tag "$source_image:$tag" "$registry/$repository:$tag"
docker push "$registry/$repository:$tag"
