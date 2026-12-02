variable "aws_region" {
  description = "AWS region for static frontend delivery."
  type        = string
  default     = "us-east-1"
}

variable "aws_account_id" {
  description = "AWS account allowed to host the frontend bucket and CloudFront distribution."
  type        = string
  default     = "590183758160"
}

variable "site_bucket_name" {
  description = "Optional globally unique S3 bucket name. Defaults to a name containing the AWS account ID."
  type        = string
  default     = null
  nullable    = true

  validation {
    condition     = var.site_bucket_name == null ? true : can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", var.site_bucket_name))
    error_message = "The bucket name must be a valid lowercase S3 bucket name."
  }
}

variable "cloudfront_price_class" {
  description = "CloudFront edge locations. PriceClass_100 reduces delivery cost."
  type        = string
  default     = "PriceClass_100"

  validation {
    condition     = contains(["PriceClass_100", "PriceClass_200", "PriceClass_All"], var.cloudfront_price_class)
    error_message = "Use PriceClass_100, PriceClass_200, or PriceClass_All."
  }
}
