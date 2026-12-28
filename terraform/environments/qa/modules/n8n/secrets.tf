resource "aws_secretsmanager_secret" "runtime" {
  name                    = "${var.name}/n8n/runtime"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-n8n-runtime"
  }
}

ephemeral "aws_secretsmanager_random_password" "patients_webhook_token" {
  password_length     = 48
  exclude_punctuation = true
}

resource "aws_secretsmanager_secret_version" "runtime" {
  secret_id = aws_secretsmanager_secret.runtime.id
  secret_string_wo = jsonencode({
    gmail_sender_email           = var.gmail_sender_email
    gmail_app_password           = var.gmail_app_password
    outlook_sender_email         = var.outlook_sender_email
    outlook_bootstrap_credential = var.outlook_bootstrap_credential
    patients_webhook_token       = ephemeral.aws_secretsmanager_random_password.patients_webhook_token.random_password
  })
  secret_string_wo_version = var.credentials_version
}
