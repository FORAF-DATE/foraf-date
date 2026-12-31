#!/usr/bin/env bash
# Puts the receipt PDF function and its runtime dependencies where Terraform zips them from.
# Run it before "terraform apply" or "terraform plan".
set -euo pipefail

root=$(cd "$(dirname "$0")/../../../../.." && pwd)
target="$root/terraform/environments/qa/.build/receipt-pdf"

rm -rf -- "$target"
mkdir -p "$target"
cp -R "$root/functions/receipt-pdf/package.json" "$root/functions/receipt-pdf/src" "$target/"
cd "$target"
npm install --omit=dev --no-package-lock --no-audit --no-fund --workspaces=false
