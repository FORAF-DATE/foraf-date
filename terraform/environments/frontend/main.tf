# Configuración para el bucket S3 que ya existe
# Usamos var.site_bucket_name directamente ya que no podemos usar data source
# debido a problemas de permisos con object lock configuration

resource "aws_s3_bucket_public_access_block" "site" {
  bucket = var.site_bucket_name

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = false
  restrict_public_buckets = false
}

resource "aws_s3_bucket_ownership_controls" "site" {
  bucket = var.site_bucket_name

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "site" {
  bucket = var.site_bucket_name

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_website_configuration" "site" {
  bucket = var.site_bucket_name

  index_document {
    suffix = "index.html"
  }

  error_document {
    key = "index.html"
  }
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
  depends_on = [aws_s3_bucket_public_access_block.site]
}
