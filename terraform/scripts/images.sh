#!/usr/bin/env bash

set -euo pipefail

usage() {
    cat <<'EOF'
Usage: bash terraform/scripts/images.sh TAG [--write-tfvars]

Builds both QA backend images for linux/amd64, pushes them to ECR and, with
--write-tfvars, writes terraform/environments/qa/backend.auto.tfvars.

Run bash terraform/scripts/start.sh first so the ECR repositories exist.
Choose a new TAG for every build because the repositories use immutable tags.
EOF
}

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
            if [[ -n "$tag" ]]; then
                printf 'Only one image tag is accepted.\n' >&2
                usage >&2
                exit 1
            fi
            tag="$1"
            shift
            ;;
    esac
done

if [[ -z "$tag" ]]; then
    usage >&2
    exit 1
fi

if ! [[ "$tag" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]]; then
    printf 'Invalid Docker tag: %s\n' "$tag" >&2
    exit 1
fi

export AWS_PROFILE="${AWS_PROFILE:-default}"
region="${AWS_REGION:-us-east-1}"

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd -- "$repo_root"

account_id="$(aws sts get-caller-identity --profile "$AWS_PROFILE" --region "$region" \
    --query Account --output text --no-cli-pager)"
account_id="${account_id//$'\r'/}"
registry="${account_id}.dkr.ecr.${region}.amazonaws.com"

for service in ms-auth ms-patients; do
    repository="foraf-date-qa-${service}"
    if ! aws ecr describe-repositories --profile "$AWS_PROFILE" --region "$region" \
        --repository-names "$repository" --no-cli-pager >/dev/null 2>&1; then
        printf 'ECR repository %s was not found. Run bash terraform/scripts/start.sh first.\n' \
            "$repository" >&2
        exit 1
    fi
done

aws ecr get-login-password --profile "$AWS_PROFILE" --region "$region" --no-cli-pager |
    docker login --username AWS --password-stdin "$registry"

for service in ms-auth ms-patients; do
    image="${registry}/foraf-date-qa-${service}:${tag}"
    printf 'Building and pushing %s\n' "$image"
    docker buildx build --platform linux/amd64 \
        -f "services/${service}/Dockerfile" \
        -t "$image" --push .
done

if [[ "$write_tfvars" == true ]]; then
    tfvars="terraform/environments/qa/backend.auto.tfvars"
    block_file="$(mktemp)"
    tmp_file="$(mktemp)"
    cat > "$block_file" <<EOF
backend_image_tags = {
  ms-auth     = "${tag}"
  ms-patients = "${tag}"
}
EOF
    if [[ -f "$tfvars" ]]; then
        awk -v blockfile="$block_file" '
            BEGIN { in_block = 0; replaced = 0 }
            {
                sub(/\r$/, "")
                if (in_block) {
                    if ($0 ~ /^[[:space:]]*}/) {
                        in_block = 0
                        if (!replaced) {
                            while ((getline line < blockfile) > 0) print line
                            close(blockfile)
                            replaced = 1
                        }
                    }
                    next
                }
                if ($0 ~ /^[[:space:]]*backend_image_tags[[:space:]]*=/) {
                    if ($0 ~ /}/) {
                        while ((getline line < blockfile) > 0) print line
                        close(blockfile)
                        replaced = 1
                    } else {
                        in_block = 1
                    }
                    next
                }
                print
            }
            END {
                if (!replaced) {
                    print ""
                    while ((getline line < blockfile) > 0) print line
                    close(blockfile)
                }
            }
        ' "$tfvars" > "$tmp_file"
        mv "$tmp_file" "$tfvars"
    else
        cp "$block_file" "$tfvars"
    fi
    rm -f "$block_file" "$tmp_file"
    printf 'Updated %s (preserved other settings)\n' "$tfvars"
fi

printf 'Images published with tag %s. Review the backend plan with:\n' "$tag"
printf '  terraform -chdir=terraform/environments/qa plan -out=backend.tfplan\n'
