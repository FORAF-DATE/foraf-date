# Frontend S3 static website + artifact publish.
# Bucket is CLI-managed to avoid the account SCP that denies s3:GetBucketObjectLockConfiguration.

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

resource "aws_s3_bucket_website_configuration" "site" {
  bucket = var.site_bucket_name

  index_document {
    suffix = "index.html"
  }

  error_document {
    key = "index.html"
  }

  depends_on = [terraform_data.bucket]
}

data "aws_iam_policy_document" "site_read" {
  statement {
    sid       = "AllowPublicWebsiteRead"
    actions   = ["s3:GetObject"]
    resources = ["arn:aws:s3:::${var.site_bucket_name}/*"]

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

locals {
  repo_root              = abspath("${path.root}/../../..")
  android_apk_path       = var.android_apk_path != "" ? var.android_apk_path : "${local.repo_root}/clients/android/app/build/outputs/apk/debug/app-debug.apk"
  desktop_installer_path = var.desktop_installer_path != "" ? var.desktop_installer_path : "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-0.1.0-x64.exe"
}

resource "terraform_data" "publish" {
  count = var.upload_frontend ? 1 : 0

  triggers_replace = [
    timestamp(),
    var.site_bucket_name,
    var.aws_region,
    var.api_base_url,
    var.patients_api_base_url,
    var.upload_android_apk,
    var.upload_desktop_installer,
    local.android_apk_path,
    local.desktop_installer_path,
    filemd5("${local.repo_root}/clients/web/package.json"),
    filemd5("${local.repo_root}/clients/web/package-lock.json"),
  ]

  lifecycle {
    precondition {
      condition     = !var.upload_android_apk || fileexists(local.android_apk_path)
      error_message = "Android APK is required but missing at '${local.android_apk_path}'. Build it first: cd clients/android; npm run cap:sync; .\\gradlew.bat assembleDebug (set VITE_API_BASE_URL and VITE_PATIENTS_API_BASE_URL before building)."
    }
    precondition {
      condition     = !var.upload_desktop_installer || fileexists(local.desktop_installer_path)
      error_message = "Desktop installer is required but missing at '${local.desktop_installer_path}'. Build it first: npm --prefix .\\clients\\desktop run build:installer (set VITE_API_BASE_URL and VITE_PATIENTS_API_BASE_URL before building)."
    }
    precondition {
      condition     = can(regex("^https?://", var.api_base_url)) && can(regex("^https?://", var.patients_api_base_url))
      error_message = "api_base_url and patients_api_base_url must be absolute http(s) URLs when publishing the frontend."
    }
  }

  provisioner "local-exec" {
    interpreter = [abspath("/") == "/" ? "pwsh" : "powershell", "-NoProfile", "-Command"]
    command     = <<-EOT
      Set-Location -LiteralPath "${local.repo_root}" -ErrorAction Stop
      $env:VITE_API_BASE_URL = "${var.api_base_url}"
      $env:VITE_PATIENTS_API_BASE_URL = "${var.patients_api_base_url}"

      Write-Output "Building web frontend..."
      npm --prefix "./clients/web" run build
      if ($LASTEXITCODE -ne 0) { throw "Web build failed" }

      Write-Output "Syncing web dist to s3://${var.site_bucket_name}/ ..."
      aws s3 sync "./clients/web/dist" "s3://${var.site_bucket_name}/" --delete --exclude "downloads/*" --cache-control "no-cache" --region "${var.aws_region}" --no-cli-pager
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

      Write-Output "Published: http://${var.site_bucket_name}.s3-website-${var.aws_region}.amazonaws.com"
    EOT
  }

  depends_on = [
    aws_s3_bucket_website_configuration.site,
    aws_s3_bucket_policy.site,
    aws_s3_bucket_public_access_block.site,
    aws_s3_bucket_server_side_encryption_configuration.site,
  ]
}
