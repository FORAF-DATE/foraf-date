# Public client downloads and a private frontend build artifact.
# Buckets are CLI-managed to avoid the account SCP that denies s3:GetBucketObjectLockConfiguration.

resource "terraform_data" "bucket" {
  input            = { bucket = var.site_bucket_name, region = var.aws_region }
  triggers_replace = [var.site_bucket_name, var.aws_region]

  provisioner "local-exec" {
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      $bucket = "${var.site_bucket_name}"
      $region = "${var.aws_region}"
      $null = aws s3api head-bucket --bucket $bucket 2>&1
      if ($LASTEXITCODE -ne 0) {
        if ($region -eq "us-east-1") {
          $createOutput = aws s3api create-bucket --bucket $bucket --region $region 2>&1
        } else {
          $createOutput = aws s3api create-bucket --bucket $bucket --region $region --create-bucket-configuration "LocationConstraint=$region" 2>&1
        }
        if ($LASTEXITCODE -ne 0) { throw "Failed to create S3 bucket $($bucket): $createOutput" }
      }
    EOT
  }

  provisioner "local-exec" {
    when        = destroy
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      $bucket = "${self.input.bucket}"
      $region = "${self.input.region}"
      $null = aws s3 rm "s3://$bucket/" --recursive --region $region 2>&1
      $null = aws s3api delete-bucket --bucket $bucket --region $region 2>&1
      exit 0
    EOT
  }
}

resource "aws_s3_bucket_public_access_block" "site" {
  bucket = var.site_bucket_name

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = false
  restrict_public_buckets = false

  depends_on = [terraform_data.bucket]
}

resource "aws_s3_bucket_ownership_controls" "site" {
  bucket = var.site_bucket_name

  rule {
    object_ownership = "BucketOwnerEnforced"
  }

  depends_on = [terraform_data.bucket]
}

resource "aws_s3_bucket_server_side_encryption_configuration" "site" {
  bucket = var.site_bucket_name

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }

  depends_on = [terraform_data.bucket]
}

data "aws_iam_policy_document" "site_read" {
  statement {
    sid       = "AllowPublicDownloadRead"
    actions   = ["s3:GetObject"]
    resources = ["arn:aws:s3:::${var.site_bucket_name}/downloads/*"]

    principals {
      type        = "*"
      identifiers = ["*"]
    }
  }
}

resource "aws_s3_bucket_policy" "site" {
  bucket     = var.site_bucket_name
  policy     = data.aws_iam_policy_document.site_read.json
  depends_on = [aws_s3_bucket_public_access_block.site, aws_s3_bucket_ownership_controls.site]
}

resource "terraform_data" "artifact_bucket" {
  input            = { bucket = var.artifact_bucket_name, region = var.aws_region }
  triggers_replace = [var.artifact_bucket_name, var.aws_region]

  provisioner "local-exec" {
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      $bucket = "${var.artifact_bucket_name}"
      $region = "${var.aws_region}"
      $null = aws s3api head-bucket --bucket $bucket 2>&1
      if ($LASTEXITCODE -ne 0) {
        if ($region -eq "us-east-1") {
          $createOutput = aws s3api create-bucket --bucket $bucket --region $region 2>&1
        } else {
          $createOutput = aws s3api create-bucket --bucket $bucket --region $region --create-bucket-configuration "LocationConstraint=$region" 2>&1
        }
        if ($LASTEXITCODE -ne 0) { throw "Failed to create private artifact bucket $($bucket): $createOutput" }
      }
    EOT
  }

  provisioner "local-exec" {
    when        = destroy
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      $bucket = "${self.input.bucket}"
      $region = "${self.input.region}"
      $null = aws s3 rm "s3://$bucket/" --recursive --region $region 2>&1
      $null = aws s3api delete-bucket --bucket $bucket --region $region 2>&1
      exit 0
    EOT
  }
}

resource "aws_s3_bucket_public_access_block" "artifact" {
  bucket = var.artifact_bucket_name

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = true
  restrict_public_buckets = true

  depends_on = [terraform_data.artifact_bucket]
}

resource "aws_s3_bucket_server_side_encryption_configuration" "artifact" {
  bucket = var.artifact_bucket_name

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }

  depends_on = [terraform_data.artifact_bucket]
}

data "aws_iam_policy_document" "artifact_read" {
  statement {
    sid       = "AllowFrontendHostToListArtifacts"
    actions   = ["s3:ListBucket"]
    resources = ["arn:aws:s3:::${var.artifact_bucket_name}"]

    principals {
      type        = "AWS"
      identifiers = [var.artifact_reader_role_arn]
    }

    condition {
      test     = "StringLike"
      variable = "s3:prefix"
      values   = ["web/*"]
    }
  }

  statement {
    sid       = "AllowFrontendHostToReadArtifacts"
    actions   = ["s3:GetObject"]
    resources = ["arn:aws:s3:::${var.artifact_bucket_name}/web/*"]

    principals {
      type        = "AWS"
      identifiers = [var.artifact_reader_role_arn]
    }
  }
}

resource "aws_s3_bucket_policy" "artifact" {
  bucket     = var.artifact_bucket_name
  policy     = data.aws_iam_policy_document.artifact_read.json
  depends_on = [aws_s3_bucket_public_access_block.artifact]
}

locals {
  repo_root              = abspath("${path.root}/../../..")
  android_apk_path       = var.android_apk_path != "" ? var.android_apk_path : "${local.repo_root}/clients/android/app/build/outputs/apk/debug/app-debug.apk"
  desktop_installer_path = var.desktop_installer_path != "" ? var.desktop_installer_path : "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-1.0.0-x64.exe"
  web_source_files = [
    for file in sort(fileset("${local.repo_root}/clients/web", "**")) : file
    if !startswith(file, "node_modules/") && !startswith(file, "dist/")
  ]
  web_artifact_version = sha256(join("", concat(
    [
      "base:${var.web_base_path}",
      "auth:${var.api_base_url}",
      "patients:${var.patients_api_base_url}",
      "catalog:${var.catalog_api_base_url}",
      "appointments:${var.appointments_api_base_url}",
      "payments:${var.payments_api_base_url}",
      "records:${var.records_api_base_url}",
      "orders:${var.orders_api_base_url}",
      "stripe:${var.stripe_publishable_key}",
    ],
    [
      for file in local.web_source_files : "${file}:${filesha256("${local.repo_root}/clients/web/${file}")}"
    ],
  )))
  web_artifact_prefix = "web/${local.web_artifact_version}"
}

resource "terraform_data" "publish" {
  count = var.upload_frontend ? 1 : 0

  triggers_replace = [
    var.site_bucket_name,
    var.artifact_bucket_name,
    var.aws_region,
    local.web_artifact_version,
    var.upload_android_apk ? try(filesha256(local.android_apk_path), null) : null,
    var.upload_desktop_installer ? try(filesha256(local.desktop_installer_path), null) : null,
  ]

  lifecycle {
    precondition {
      condition     = !var.upload_android_apk || fileexists(local.android_apk_path)
      error_message = "Android APK is required but missing at '${local.android_apk_path}'. Build it first: cd clients/android; npm run cap:sync; .\\gradlew.bat assembleDebug (set VITE_API_BASE_URL and VITE_PATIENTS_API_BASE_URL before building)."
    }
    precondition {
      condition     = !var.upload_desktop_installer || fileexists(local.desktop_installer_path)
      error_message = "Desktop installer is required but missing at '${local.desktop_installer_path}'. Build it first: npm run build:installer --workspace foraf-date-desktop (set VITE_API_BASE_URL and VITE_PATIENTS_API_BASE_URL before building)."
    }
    precondition {
      condition     = can(regex("^(/|https?://)", var.api_base_url)) && can(regex("^(/|https?://)", var.patients_api_base_url))
      error_message = "api_base_url and patients_api_base_url must be relative paths or absolute http(s) URLs when publishing the frontend."
    }
  }

  provisioner "local-exec" {
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      Set-Location -LiteralPath "${local.repo_root}" -ErrorAction Stop
      $env:VITE_BASE_PATH = "${var.web_base_path}"
      $env:VITE_API_BASE_URL = "${var.api_base_url}"
      $env:VITE_PATIENTS_API_BASE_URL = "${var.patients_api_base_url}"
      $env:VITE_CATALOG_API_BASE_URL = "${var.catalog_api_base_url}"
      $env:VITE_APPOINTMENTS_API_BASE_URL = "${var.appointments_api_base_url}"
      $env:VITE_PAYMENTS_API_BASE_URL = "${var.payments_api_base_url}"
      $env:VITE_RECORDS_API_BASE_URL = "${var.records_api_base_url}"
      $env:VITE_ORDERS_API_BASE_URL = "${var.orders_api_base_url}"
      $env:VITE_STRIPE_PUBLISHABLE_KEY = "${var.stripe_publishable_key}"

      Write-Output "Building web frontend..."
      npm --prefix "./clients/web" run build
      if ($LASTEXITCODE -ne 0) { throw "Web build failed" }

      Write-Output "Uploading private web artifact to s3://${var.artifact_bucket_name}/${local.web_artifact_prefix}/ ..."
      aws s3 sync "./clients/web/dist" "s3://${var.artifact_bucket_name}/${local.web_artifact_prefix}/" --delete --cache-control "no-cache" --region "${var.aws_region}" --no-cli-pager
      if ($LASTEXITCODE -ne 0) { throw "Web sync failed" }

      if ("${var.upload_android_apk}" -eq "true") {
        Write-Output "Uploading Android APK..."
        aws s3 cp "${local.android_apk_path}" "s3://${var.site_bucket_name}/downloads/android/app.apk" --content-type "application/vnd.android.package-archive" --cache-control "public, max-age=300" --region "${var.aws_region}" --no-cli-pager
        if ($LASTEXITCODE -ne 0) { throw "Android APK upload failed" }
      }

      if ("${var.upload_desktop_installer}" -eq "true") {
        Write-Output "Uploading desktop installer..."
        aws s3 cp "${local.desktop_installer_path}" "s3://${var.site_bucket_name}/downloads/desktop/installer.exe" --content-type "application/octet-stream" --cache-control "public, max-age=300" --region "${var.aws_region}" --no-cli-pager
        if ($LASTEXITCODE -ne 0) { throw "Desktop installer upload failed" }
      }

      Write-Output "Published private web artifact: s3://${var.artifact_bucket_name}/${local.web_artifact_prefix}/"
    EOT
  }

  depends_on = [
    aws_s3_bucket_policy.site,
    aws_s3_bucket_public_access_block.site,
    aws_s3_bucket_server_side_encryption_configuration.site,
    aws_s3_bucket_policy.artifact,
    aws_s3_bucket_public_access_block.artifact,
    aws_s3_bucket_server_side_encryption_configuration.artifact,
  ]
}
