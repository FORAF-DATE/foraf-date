variable "aws_region" {
  description = "AWS region for static frontend delivery."
  type        = string
  default     = "us-east-1"
}

variable "aws_account_id" {
  description = "AWS account allowed to host the frontend bucket."
  type        = string
  default     = "590183758160"
}

variable "site_bucket_name" {
  description = "Name of the pre-created, globally unique S3 website bucket."
  type        = string
  default     = "foraf-date-qa"
  nullable    = false

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", var.site_bucket_name))
    error_message = "The bucket name must be a valid lowercase S3 bucket name."
  }
}
