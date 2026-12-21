# Tells MS-Auth when the directory disables or deletes a staff account, or removes a member from a group, so it can
# end the sessions of that person at once:
#
#   directory security log -> CloudWatch Logs -> subscription filter -> function in the VPC -> MS-Auth
#
# The notice is sent with a shared secret that both sides read from Secrets Manager.

data "aws_secretsmanager_random_password" "notice" {
  password_length            = 48
  exclude_characters         = "\"'`\\$@/:;%&|<>(){}[],. "
  require_each_included_type = true
}

resource "aws_secretsmanager_secret" "notice" {
  name                    = "${var.name}/directory/notice-secret"
  description             = "Secret that the directory notice function presents to MS-Auth"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-directory-notice-secret"
  }
}

resource "aws_secretsmanager_secret_version" "notice" {
  secret_id                = aws_secretsmanager_secret.notice.id
  secret_string_wo         = jsonencode({ secret = data.aws_secretsmanager_random_password.notice.random_password })
  secret_string_wo_version = 1
}

# The directory writes its domain controllers' security log here once it may create streams in the group.
resource "aws_cloudwatch_log_group" "directory" {
  name              = "/aws/directoryservice/${var.directory_id}"
  retention_in_days = 7

  tags = {
    Name = "${var.name}-directory-security-log"
  }
}

data "aws_caller_identity" "current" {}

data "aws_iam_policy_document" "directory_logs" {
  statement {
    effect    = "Allow"
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.directory.arn}:*"]

    principals {
      type        = "Service"
      identifiers = ["ds.amazonaws.com"]
    }
  }
}

resource "aws_cloudwatch_log_resource_policy" "directory" {
  policy_name     = "${var.name}-directory-security-log"
  policy_document = data.aws_iam_policy_document.directory_logs.json
}

resource "aws_directory_service_log_subscription" "this" {
  directory_id   = var.directory_id
  log_group_name = aws_cloudwatch_log_group.directory.name

  depends_on = [aws_cloudwatch_log_resource_policy.directory]
}

resource "aws_security_group" "function" {
  name        = "${var.name}-directory-notice"
  description = "Directory notice function"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-directory-notice-sg"
  }
}

resource "aws_vpc_security_group_egress_rule" "to_alb" {
  security_group_id            = aws_security_group.function.id
  referenced_security_group_id = var.alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = var.notice_port
  to_port                      = var.notice_port
}

resource "aws_vpc_security_group_egress_rule" "to_endpoints" {
  security_group_id            = aws_security_group.function.id
  referenced_security_group_id = var.endpoints_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_function" {
  security_group_id            = var.alb_security_group_id
  referenced_security_group_id = aws_security_group.function.id
  ip_protocol                  = "tcp"
  from_port                    = var.notice_port
  to_port                      = var.notice_port
  description                  = "Directory notice function to the internal notices listener"
}

resource "aws_vpc_security_group_ingress_rule" "endpoints_from_function" {
  security_group_id            = var.endpoints_security_group_id
  referenced_security_group_id = aws_security_group.function.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443
  description                  = "Directory notice function to Secrets Manager"
}

data "archive_file" "function" {
  type        = "zip"
  source_file = "${path.module}/lambda/index.mjs"
  output_path = "${path.module}/lambda/function.zip"
}

# Notices that could not be delivered after the retries end up here instead of being lost.
resource "aws_sqs_queue" "undelivered" {
  name                      = "${var.name}-directory-notice-undelivered"
  message_retention_seconds = 1209600

  tags = {
    Name = "${var.name}-directory-notice-undelivered"
  }
}

resource "aws_cloudwatch_log_group" "function" {
  name              = "/aws/lambda/${var.name}-directory-notice"
  retention_in_days = 14
}

resource "aws_lambda_function" "notice" {
  function_name    = "${var.name}-directory-notice"
  role             = var.role_arn
  runtime          = "nodejs22.x"
  handler          = "index.handler"
  filename         = data.archive_file.function.output_path
  source_code_hash = data.archive_file.function.output_base64sha256
  timeout          = 15
  memory_size      = 128

  environment {
    variables = {
      NOTICE_URL       = var.notice_url
      NOTICE_SECRET_ID = aws_secretsmanager_secret.notice.arn
    }
  }

  vpc_config {
    subnet_ids         = var.subnet_ids
    security_group_ids = [aws_security_group.function.id]
  }

  logging_config {
    log_format = "Text"
    log_group  = aws_cloudwatch_log_group.function.name
  }

  tags = {
    Name = "${var.name}-directory-notice"
  }

  depends_on = [aws_secretsmanager_secret_version.notice]
}

# CloudWatch Logs calls the function asynchronously: two more attempts, then the undelivered queue.
resource "aws_lambda_function_event_invoke_config" "notice" {
  function_name          = aws_lambda_function.notice.function_name
  maximum_retry_attempts = 2

  destination_config {
    on_failure {
      destination = aws_sqs_queue.undelivered.arn
    }
  }
}

resource "aws_lambda_permission" "from_logs" {
  statement_id   = "AllowDirectoryLogSubscription"
  action         = "lambda:InvokeFunction"
  function_name  = aws_lambda_function.notice.function_name
  principal      = "logs.amazonaws.com"
  source_arn     = "${aws_cloudwatch_log_group.directory.arn}:*"
  source_account = data.aws_caller_identity.current.account_id
}

# 4725 account disabled, 4726 account deleted, 4729 member removed from a security group.
resource "aws_cloudwatch_log_subscription_filter" "notice" {
  name            = "${var.name}-directory-notice"
  log_group_name  = aws_cloudwatch_log_group.directory.name
  filter_pattern  = "?\"<EventID>4725</EventID>\" ?\"<EventID>4726</EventID>\" ?\"<EventID>4729</EventID>\""
  destination_arn = aws_lambda_function.notice.arn

  depends_on = [aws_lambda_permission.from_logs]
}
