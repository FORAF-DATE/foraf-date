#!/usr/bin/env bash

set -euo pipefail

usage() {
    cat <<'EOF'
Usage: bash terraform/scripts/images.sh SERVICE TAG [--write-tfvars]

Builds one QA backend image for linux/amd64, pushes it to ECR and, with
--write-tfvars, updates only that service's entry in
terraform/environments/qa/backend.auto.tfvars.

SERVICE must match a directory under services/ with a Dockerfile
(for example, ms-auth or ms-patients).

Run bash terraform/scripts/start.sh first so the ECR repository exists.
Choose a new TAG for every build because the repositories use immutable tags.
Run the command once per service to give each service its own tag.
EOF
}

service=''
tag=''
write_tfvars=false

while [[ $# -gt 0 ]]; do
    case "$1" in
        --write-tfvars)
            write_tfvars=true
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        -*)
            printf 'Unknown option: %s\n' "$1" >&2
            usage >&2
            exit 1
            ;;
        *)
            if [[ -z "$service" ]]; then
                service="$1"
            elif [[ -z "$tag" ]]; then
                tag="$1"
            else
                printf 'Only one service and one tag are accepted.\n' >&2
                usage >&2
                exit 1
            fi
            shift
            ;;
    esac
done

if [[ -z "$service" || -z "$tag" ]]; then
    usage >&2
    exit 1
fi

if ! [[ "$tag" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]]; then
    printf 'Invalid Docker tag: %s\n' "$tag" >&2
    exit 1
fi

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd -- "$repo_root"

if ! [[ "$service" =~ ^[A-Za-z0-9][A-Za-z0-9_.-]*$ ]] || [[ ! -f "services/${service}/Dockerfile" ]]; then
    printf 'Unknown service: %s. Expected services/%s/Dockerfile.\n' "$service" "$service" >&2
    exit 1
fi

export AWS_PROFILE="${AWS_PROFILE:-default}"
region="${AWS_REGION:-us-east-1}"

account_id="$(aws sts get-caller-identity --profile "$AWS_PROFILE" --region "$region" \
    --query Account --output text --no-cli-pager)"
account_id="${account_id//$'\r'/}"
registry="${account_id}.dkr.ecr.${region}.amazonaws.com"

repository="foraf-date-qa-${service}"
if ! aws ecr describe-repositories --profile "$AWS_PROFILE" --region "$region" \
    --repository-names "$repository" --no-cli-pager >/dev/null 2>&1; then
    printf 'ECR repository %s was not found. Run bash terraform/scripts/start.sh first.\n' \
        "$repository" >&2
    exit 1
fi

aws ecr get-login-password --profile "$AWS_PROFILE" --region "$region" --no-cli-pager |
    docker login --username AWS --password-stdin "$registry"

image="${registry}/${repository}:${tag}"
printf 'Building and pushing %s\n' "$image"
docker buildx build --platform linux/amd64 \
    -f "services/${service}/Dockerfile" \
    -t "$image" --push .

if [[ "$write_tfvars" == true ]]; then
    tfvars="terraform/environments/qa/backend.auto.tfvars"
    tmp_file="$(mktemp)"

    if [[ -f "$tfvars" ]]; then
        awk -v service="$service" -v tag="$tag" '
            BEGIN { in_block = 0; replaced = 0; block_seen = 0 }
            {
                line = $0
                sub(/\r$/, "", line)
                if (in_block) {
                    if (line ~ /^[[:space:]]*}/) {
                        if (!replaced) {
                            printf "  %s = \"%s\"\n", service, tag
                            replaced = 1
                        }
                        in_block = 0
                        print line
                        next
                    }
                    if (!replaced && line ~ ("^[[:space:]]*" service "[[:space:]]*=")) {
                        printf "  %s = \"%s\"\n", service, tag
                        replaced = 1
                        next
                    }
                    print line
                    next
                }
                if (line ~ /^[[:space:]]*backend_image_tags[[:space:]]*=/) {
                    block_seen = 1
                    if (line ~ /^[[:space:]]*backend_image_tags[[:space:]]*=[[:space:]]*(null|\{[[:space:]]*\})[[:space:]]*$/) {
                        print "backend_image_tags = {"
                        printf "  %s = \"%s\"\n", service, tag
                        print "}"
                        replaced = 1
                        next
                    }
                    if (line ~ /}/) {
                        print "Inline backend_image_tags is not supported; rewrite it as a block." > "/dev/stderr"
                        exit 2
                    }
                    in_block = 1
                    print line
                    next
                }
                print line
            }
            END {
                if (!block_seen) {
                    print ""
                    print "backend_image_tags = {"
                    printf "  %s = \"%s\"\n", service, tag
                    print "}"
                }
            }
        ' "$tfvars" > "$tmp_file"
    else
        {
            printf 'backend_image_tags = {\n'
            printf '  %s = "%s"\n' "$service" "$tag"
            printf '}\n'
        } > "$tmp_file"
    fi

    mv "$tmp_file" "$tfvars"
    printf 'Updated %s for %s (preserved other settings)\n' "$tfvars" "$service"
fi

printf 'Published %s with tag %s. Review the backend plan with:\n' "$service" "$tag"
printf '  terraform -chdir=terraform/environments/qa plan -out=backend.tfplan\n'
