#!/usr/bin/env bash
set -euo pipefail

secret_name='foraf-date-qa/auth-jwt-signing-key'
parameter_name='/foraf-date/qa/jwt/public-key-b64'
: "${AWS_ACCESS_KEY_ID:?Set AWS_ACCESS_KEY_ID in the QA GitHub environment}"
: "${AWS_SECRET_ACCESS_KEY:?Set AWS_SECRET_ACCESS_KEY in the QA GitHub environment}"
: "${AWS_SESSION_TOKEN:?Set AWS_SESSION_TOKEN in the QA GitHub environment}"
: "${TF_VAR_aws_account_id:?Set QA_AWS_ACCOUNT_ID in the QA GitHub environment}"
account=$(aws sts get-caller-identity --query Account --output text)
if [[ "$account" != "$TF_VAR_aws_account_id" ]]; then
    echo '::error::The runner is authenticated to a different AWS account than QA.'
    exit 1
fi

umask 077
work_dir=$(mktemp -d)
trap 'rm -f -- "$work_dir"/{aws-error.json,private.pem,private.b64,policy.json}; rmdir -- "$work_dir"' EXIT

secret=''
if ! secret=$(aws secretsmanager describe-secret --secret-id "$secret_name" 2>"$work_dir/aws-error.json"); then
    if ! grep -Fq 'ResourceNotFoundException' "$work_dir/aws-error.json"; then
        cat "$work_dir/aws-error.json" >&2
        exit 1
    fi
fi

public_key=''
if ! public_key=$(aws ssm get-parameter --name "$parameter_name" --query Parameter.Value --output text 2>"$work_dir/aws-error.json"); then
    if ! grep -Fq 'ParameterNotFound' "$work_dir/aws-error.json"; then
        cat "$work_dir/aws-error.json" >&2
        exit 1
    fi
fi

if [[ -z "$secret" && -n "$public_key" ]]; then
    echo '::error::The QA JWT public parameter exists without its signing secret. Restore the original secret before continuing.'
    exit 1
fi
if [[ -z "$secret" ]]; then
    aws secretsmanager create-secret --name "$secret_name" >/dev/null
    secret=$(aws secretsmanager describe-secret --secret-id "$secret_name")
fi
secret_arn=$(jq -er '.ARN | select(type == "string" and length > 0)' <<< "$secret")
if jq -e '.DeletedDate != null' <<< "$secret" >/dev/null; then
    echo '::error::The QA signing secret is scheduled for deletion. Restore it before continuing.'
    exit 1
fi

if ! jq -e '[.VersionIdsToStages // {} | .[] | .[]] | index("AWSCURRENT") != null' <<< "$secret" >/dev/null; then
    if [[ -n "$public_key" ]] || jq -e '(.VersionIdsToStages // {}) | length > 0' <<< "$secret" >/dev/null; then
        echo '::error::The existing QA JWT key is missing AWSCURRENT. Restore the original version before continuing.'
        exit 1
    fi
    # Protect the private value before uploading it. Terraform replaces this
    # initial policy with the one that allows only the Auth instance to read it.
    jq -n --arg arn "$secret_arn" '{Version:"2012-10-17",Statement:[{
        Sid:"DenyEC2AccessDuringInitialization",Effect:"Deny",Principal:"*",Action:"secretsmanager:*",
        Resource:$arn,Condition:{Null:{"ec2:SourceInstanceArn":"false"}}
    }]}' > "$work_dir/policy.json"
    aws secretsmanager put-resource-policy --secret-id "$secret_arn" --block-public-policy \
        --resource-policy "file://$work_dir/policy.json" >/dev/null
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$work_dir/private.pem" 2>/dev/null
    base64 -w0 "$work_dir/private.pem" > "$work_dir/private.b64"
    aws secretsmanager put-secret-value --secret-id "$secret_arn" \
        --secret-string "file://$work_dir/private.b64" >/dev/null
fi

if [[ -z "$public_key" ]]; then
    if [[ ! -s "$work_dir/private.pem" ]]; then
        aws secretsmanager get-secret-value --secret-id "$secret_arn" --query SecretString --output text |
            base64 --decode > "$work_dir/private.pem"
    fi
    public_key=$(openssl pkey -in "$work_dir/private.pem" -pubout | base64 -w0)
    aws ssm put-parameter --name "$parameter_name" --type String --value "$public_key" --no-overwrite >/dev/null
fi

if ! printf '%s' "$public_key" | base64 --decode | openssl rsa -pubin -noout >/dev/null 2>&1; then
    echo '::error::The QA public key parameter must contain a Base64-encoded RSA public PEM.'
    exit 1
fi

echo 'QA JWT signing secret and public key parameter are ready.'
if [[ "${1:-}" != '--initialize-only' ]]; then
    jwt=$(jq -cn --arg arn "$secret_arn" --arg public "$public_key" '{
        private_key_secret_arn: $arn, public_key_b64: $public,
        issuer: (env.QA_JWT_ISSUER // "ms-auth"), audience: (env.QA_JWT_AUDIENCE // "foraf-date"),
        key_id: (env.QA_JWT_KEY_ID // "qa-rs256-v1")
    }')
    printf 'TF_VAR_jwt=%s\n' "$jwt" >> "${GITHUB_ENV:?}"
fi
