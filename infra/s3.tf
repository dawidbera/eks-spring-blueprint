resource "random_id" "s3_suffix" {
  byte_length = 4
}

locals {
  effective_s3_bucket_name = coalesce(
    var.s3_bucket_name,
    "${var.cluster_name}-data-${random_id.s3_suffix.hex}"
  )
}

resource "aws_s3_bucket" "app_data" {
  bucket        = local.effective_s3_bucket_name
  force_destroy = true
}

resource "aws_s3_bucket_versioning" "app_data" {
  bucket = aws_s3_bucket.app_data.id

  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "app_data" {
  bucket = aws_s3_bucket.app_data.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_public_access_block" "app_data" {
  bucket = aws_s3_bucket.app_data.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
