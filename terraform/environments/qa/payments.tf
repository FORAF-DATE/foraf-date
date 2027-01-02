# What MS-Payments needs besides its Fargate service: its tables, the receipts bucket, the function that draws
# the PDF of each receipt, and the Stripe secrets.

locals {
  # Created by the deploy workflow with the AWS CLI: the lab denies reading an aws_s3_bucket.
  receipts_bucket = "foraf-date-qa-receipts-${var.aws_account_id}"

  # Keys and indexes of PaymentTables.java. Every key attribute is a string.
  payment_tables = {
    payments = {
      key = "paymentId"
      indexes = {
        byAppointment     = ["appointmentId"]
        byPatient         = ["patientId", "createdAt"]
        byProviderPayment = ["providerPaymentId"]
        byProcessing      = ["processing", "createdAt"]
        byRefundDeadline  = ["awaitingRefund", "refundDeadline"]
      }
    }
    movements = {
      key = "movementId"
      indexes = {
        byPayment = ["paymentId", "createdAt"]
        byPatient = ["patientId", "createdAt"]
        byDay     = ["day", "createdAt"]
      }
    }
    appointment_payment_locks = { key = "appointmentId", indexes = {} }
    receipts = {
      key = "receiptId"
      indexes = {
        byPayment          = ["paymentId"]
        byVerificationCode = ["verificationCode"]
      }
    }
    pending_receipts = { key = "receiptId", indexes = {} }
    idempotency_keys = { key = "key", indexes = {} }
    processed_events = { key = "eventId", indexes = {} }
    outbox_events    = { key = "eventId", indexes = {} }
    job_locks        = { key = "job", indexes = {} }
  }
}

resource "aws_dynamodb_table" "payments" {
  for_each = local.payment_tables

  # The service reads its tables by these names.
  name         = each.key
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = each.value.key

  dynamic "attribute" {
    for_each = toset(concat([each.value.key], flatten(values(each.value.indexes))))

    content {
      name = attribute.value
      type = "S"
    }
  }

  dynamic "global_secondary_index" {
    for_each = each.value.indexes

    content {
      name            = global_secondary_index.key
      hash_key        = global_secondary_index.value[0]
      range_key       = try(global_secondary_index.value[1], null)
      projection_type = "ALL"
    }
  }

  dynamic "ttl" {
    for_each = each.key == "idempotency_keys" ? [1] : []

    content {
      attribute_name = "expiresAt"
      enabled        = true
    }
  }

  tags = {
    Name = "${local.name}-${each.key}"
  }
}

resource "aws_s3_bucket_public_access_block" "receipts" {
  bucket = local.receipts_bucket

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_sqs_queue" "receipt_pdf_dead" {
  name                      = "${local.name}-receipt-pdf-dead"
  message_retention_seconds = 1209600
}

resource "aws_sqs_queue" "receipt_pdf" {
  name                       = "${local.name}-receipt-pdf"
  visibility_timeout_seconds = 180

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.receipt_pdf_dead.arn
    maxReceiveCount     = 5
  })
}

resource "aws_sqs_queue_policy" "receipt_pdf" {
  queue_url = aws_sqs_queue.receipt_pdf.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "s3.amazonaws.com" }
      Action    = "sqs:SendMessage"
      Resource  = aws_sqs_queue.receipt_pdf.arn
      Condition = {
        ArnEquals    = { "aws:SourceArn" = "arn:aws:s3:::${local.receipts_bucket}" }
        StringEquals = { "aws:SourceAccount" = var.aws_account_id }
      }
    }]
  })
}

# A disabled trigger raises no error anywhere: the only sign is that the requests for PDFs get old.
resource "aws_cloudwatch_metric_alarm" "receipt_pdf_waiting" {
  alarm_name          = "${local.name}-receipt-pdf-waiting"
  alarm_description   = "A receipt has waited more than 5 minutes for its PDF"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 1
  metric_name         = "ApproximateAgeOfOldestMessage"
  namespace           = "AWS/SQS"
  period              = 300
  statistic           = "Maximum"
  threshold           = 300
  treat_missing_data  = "notBreaching"

  dimensions = {
    QueueName = aws_sqs_queue.receipt_pdf.name
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "receipt_pdf_failed" {
  alarm_name          = "${local.name}-receipt-pdf-failed"
  alarm_description   = "A receipt PDF failed 5 times and waits in the dead-letter queue"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "ApproximateNumberOfMessagesVisible"
  namespace           = "AWS/SQS"
  period              = 300
  statistic           = "Maximum"
  threshold           = 1
  treat_missing_data  = "notBreaching"

  dimensions = {
    QueueName = aws_sqs_queue.receipt_pdf_dead.name
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
}

# Only the .json documents announce themselves: the PDF written next to them must not start the function again.
resource "aws_s3_bucket_notification" "receipts" {
  bucket = local.receipts_bucket

  queue {
    queue_arn     = aws_sqs_queue.receipt_pdf.arn
    events        = ["s3:ObjectCreated:*"]
    filter_suffix = ".json"
  }

  depends_on = [aws_sqs_queue_policy.receipt_pdf]
}

# scripts/ci/build-receipt-pdf.sh leaves the function and its dependencies here before every apply.
data "archive_file" "receipt_pdf" {
  type        = "zip"
  source_dir  = "${path.module}/.build/receipt-pdf"
  output_path = "${path.module}/.build/receipt-pdf.zip"
}

resource "aws_lambda_function" "receipt_pdf" {
  function_name    = "${local.name}-receipt-pdf"
  role             = local.frontend_artifact_reader_arn
  runtime          = "nodejs22.x"
  handler          = "src/handler.handler"
  filename         = data.archive_file.receipt_pdf.output_path
  source_code_hash = data.archive_file.receipt_pdf.output_base64sha256
  timeout          = 30
  memory_size      = 256

  environment {
    variables = {
      # The web address the QR of a receipt opens.
      RECEIPT_VERIFY_BASE_URL = "${local.fargate_api_origin}/qa"
    }
  }
}

resource "aws_lambda_event_source_mapping" "receipt_pdf" {
  event_source_arn = aws_sqs_queue.receipt_pdf.arn
  function_name    = aws_lambda_function.receipt_pdf.arn
  batch_size       = 5
}

# The Stripe keys come from GitHub secrets and are written only to Secrets Manager, never to the state.
resource "aws_secretsmanager_secret" "stripe" {
  name                    = "${local.name}/stripe"
  recovery_window_in_days = 0

  tags = {
    Name = "${local.name}-stripe"
  }
}

resource "aws_secretsmanager_secret_version" "stripe" {
  secret_id = aws_secretsmanager_secret.stripe.id
  secret_string_wo = jsonencode({
    secret_key     = var.pay_stripe_secret_key
    webhook_secret = var.pay_stripe_webhook_secret
  })
  secret_string_wo_version = var.pay_stripe_credentials_version
}

# The secret MS-Payments presents to MS-Appointments. It has its own entry so that adding it does not rotate
# the secrets the other services already share.
resource "aws_secretsmanager_secret" "appointments_internal" {
  name                    = "${local.name}/appointments-internal"
  recovery_window_in_days = 0

  tags = {
    Name = "${local.name}-appointments-internal"
  }
}

ephemeral "aws_secretsmanager_random_password" "appointments_internal" {
  password_length     = 48
  exclude_punctuation = true
}

resource "aws_secretsmanager_secret_version" "appointments_internal" {
  secret_id = aws_secretsmanager_secret.appointments_internal.id
  secret_string_wo = jsonencode({
    appointments = ephemeral.aws_secretsmanager_random_password.appointments_internal.random_password
  })
  secret_string_wo_version = 1
}
