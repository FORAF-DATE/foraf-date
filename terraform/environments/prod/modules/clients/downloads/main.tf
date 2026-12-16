terraform {
  required_version = ">= 1.11.0, < 2.0.0"

  backend "s3" {}

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }
}

variable "aws_region" {
  description = "Region of the production public downloads bucket."
  type        = string
}

variable "aws_account_id" {
  description = "AWS account allowed to publish the production downloads."
  type        = string
}

variable "frontend_bucket_name" {
  description = "Existing production bucket that serves the public downloads."
  type        = string
}

provider "aws" {
  region              = var.aws_region
  allowed_account_ids = [var.aws_account_id]
}

locals {
  bucket_url = "https://${var.frontend_bucket_name}.s3.${var.aws_region}.amazonaws.com"
  downloads = {
    "downloads/android/app.apk" = {
      source       = "dist/android/app-debug.apk"
      content_type = "application/vnd.android.package-archive"
    }
    "downloads/desktop/installer.exe" = {
      source       = one(fileset(path.module, "dist/windows/FORAF-DATE-Desktop-Setup-*-x64.exe"))
      content_type = "application/octet-stream"
    }
  }
}

output "android_download_url" {
  value = "${local.bucket_url}/${aws_s3_object.download["downloads/android/app.apk"].key}"
}

output "desktop_download_url" {
  value = "${local.bucket_url}/${aws_s3_object.download["downloads/desktop/installer.exe"].key}"
}

resource "aws_s3_object" "download" {
  for_each = local.downloads

  bucket              = var.frontend_bucket_name
  key                 = each.key
  source              = "${path.module}/${each.value.source}"
  source_hash         = filemd5("${path.module}/${each.value.source}")
  content_type        = each.value.content_type
  content_disposition = "attachment; filename=${basename(each.key)}"
  cache_control       = "public, max-age=300"
}
