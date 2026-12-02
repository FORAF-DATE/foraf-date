output "aws_region" {
  value = var.aws_region
}

output "site_bucket_name" {
  value = var.site_bucket_name
}

output "site_url" {
  value = "http://${aws_s3_bucket_website_configuration.site.website_endpoint}"
}

output "android_download_url_prefix" {
  value = "http://${aws_s3_bucket_website_configuration.site.website_endpoint}/downloads/android/"
}

output "desktop_download_url_prefix" {
  value = "http://${aws_s3_bucket_website_configuration.site.website_endpoint}/downloads/desktop/"
}
