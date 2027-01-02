# What MS-Clinical-Orders needs besides its Fargate service: the private bucket of the orders and their results.

locals {
  # Created by the deploy workflow with the AWS CLI: the lab denies reading an aws_s3_bucket.
  orders_bucket = "foraf-date-qa-orders-${var.aws_account_id}"
}

resource "aws_s3_bucket_public_access_block" "orders" {
  bucket = local.orders_bucket

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# The web sends and reads the result files straight to the bucket, with the signed addresses the service gives.
resource "aws_s3_bucket_cors_configuration" "orders" {
  count = local.backend_image_tags == null ? 0 : 1

  bucket = local.orders_bucket

  cors_rule {
    allowed_methods = ["GET", "PUT"]
    allowed_origins = [local.fargate_api_origin]
    allowed_headers = ["*"]
    max_age_seconds = 3000
  }
}
