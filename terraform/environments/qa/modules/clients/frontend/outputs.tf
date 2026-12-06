output "site_bucket_name" {
  description = "Name of the S3 bucket used for the static website."
  value       = var.site_bucket_name
}

output "site_url" {
  description = "HTTPS URL for the deployed web client and its same-origin API."
  value       = try("https://${aws_cloudfront_distribution.site[0].domain_name}", null)
}

output "android_download_url" {
  description = "URL to download Android APK (if uploaded)."
  value       = var.upload_android_apk ? "http://${aws_s3_bucket_website_configuration.site.website_endpoint}/downloads/android/app.apk" : null
}

output "desktop_download_url" {
  description = "URL to download Desktop installer (if uploaded)."
  value       = var.upload_desktop_installer ? "http://${aws_s3_bucket_website_configuration.site.website_endpoint}/downloads/desktop/installer.exe" : null
}

output "aws_region" {
  description = "AWS region where the S3 bucket is located."
  value       = var.aws_region
}
