resource "aws_secretsmanager_secret" "auth_key" {
  name                    = "${var.name}/backend-patients-auth-key"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-backend-patients-auth-key"
  }
}

ephemeral "aws_secretsmanager_random_password" "auth_key" {
  password_length     = 48
  exclude_punctuation = true
}

resource "aws_secretsmanager_secret_version" "auth_key" {
  secret_id                = aws_secretsmanager_secret.auth_key.id
  secret_string_wo         = ephemeral.aws_secretsmanager_random_password.auth_key.random_password
  secret_string_wo_version = 1
}
