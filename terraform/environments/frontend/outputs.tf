output "aws_region" {
  value = var.aws_region
}

output "site_bucket_name" {
  value = aws_s3_bucket.site.id
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.site.id
}

output "site_url" {
  value = "https://${aws_cloudfront_distribution.site.domain_name}"
}

output "android_download_url_prefix" {
  value = "https://${aws_cloudfront_distribution.site.domain_name}/downloads/android/"
}

output "desktop_download_url_prefix" {
  value = "https://${aws_cloudfront_distribution.site.domain_name}/downloads/desktop/"
}
