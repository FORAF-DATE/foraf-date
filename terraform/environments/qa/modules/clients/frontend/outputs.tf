output "site_bucket_name" {
  description = "Name of the S3 bucket used for public client downloads."
  value       = var.site_bucket_name
}

output "artifact_bucket_name" {
  description = "Name of the private S3 bucket storing web build artifacts."
  value       = var.artifact_bucket_name
}

output "artifact_prefix" {
  description = "Versioned S3 prefix for the uploaded web build."
  value       = var.upload_frontend ? local.web_artifact_prefix : null
  depends_on  = [terraform_data.publish]
}

output "android_download_url" {
  description = "URL to download Android APK (if uploaded)."
  value       = var.upload_android_apk ? "https://${var.site_bucket_name}.s3.${var.aws_region}.amazonaws.com/downloads/android/app.apk" : null
}

output "desktop_download_url" {
  description = "URL to download Desktop installer (if uploaded)."
  value       = var.upload_desktop_installer ? "https://${var.site_bucket_name}.s3.${var.aws_region}.amazonaws.com/downloads/desktop/installer.exe" : null
}

output "aws_region" {
  description = "AWS region where the S3 bucket is located."
  value       = var.aws_region
}
