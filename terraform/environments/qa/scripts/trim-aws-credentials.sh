#!/usr/bin/env bash
# Strips the whitespace and line breaks that a pasted GitHub secret can keep around an AWS credential, so the later
# steps of the job receive the clean value. Run it before any step that calls AWS.
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/trim-env.sh"

names=(AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN)
trim_env "${names[@]}"

# The session token is optional: long-lived keys do not have one.
for name in AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY; do
  if [[ -z "${!name}" ]]; then
    echo "::error::The secret $name is empty or missing in the QA environment"
    exit 1
  fi
done

for name in "${names[@]}"; do
  if [[ -n "${!name}" ]]; then
    echo "::add-mask::${!name}"
    printf '%s<<FORAF_VALUE\n%s\nFORAF_VALUE\n' "$name" "${!name}" >> "$GITHUB_ENV"
  fi
done
