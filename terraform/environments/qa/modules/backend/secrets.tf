# Preserve the legacy secret during the migration so existing QA instances can
# still bootstrap before the JWT deployment is complete.
resource "aws_secretsmanager_secret" "auth_key" {
  name                    = "${var.name}/backend-patients-auth-key"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-backend-patients-auth-key"
  }
}

resource "aws_secretsmanager_secret_policy" "jwt_signing_key" {
  secret_arn          = var.jwt.private_key_secret_arn
  block_public_policy = true

  lifecycle {
    precondition {
      condition     = var.jwt.private_key_secret_arn != aws_secretsmanager_secret.auth_key.arn
      error_message = "Use a dedicated QA JWT signing secret instead of the legacy shared service key."
    }
  }

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "DenySigningKeyReadOutsideAuthVpc"
        Effect    = "Deny"
        Principal = "*"
        Action    = "secretsmanager:GetSecretValue"
        Resource  = var.jwt.private_key_secret_arn
        Condition = { StringNotEquals = { "aws:Ec2InstanceSourceVpc" = var.vpc_id } }
      },
      {
        Sid       = "DenySigningKeyReadOutsideAuthInstance"
        Effect    = "Deny"
        Principal = "*"
        Action    = "secretsmanager:GetSecretValue"
        Resource  = var.jwt.private_key_secret_arn
        Condition = { NotIpAddress = { "aws:Ec2InstanceSourcePrivateIPv4" = "${var.auth_private_ip}/32" } }
      },
      {
        Sid       = "DenyEC2SigningKeyChanges"
        Effect    = "Deny"
        Principal = "*"
        Action = [
          "secretsmanager:PutResourcePolicy",
          "secretsmanager:DeleteResourcePolicy",
          "secretsmanager:PutSecretValue",
          "secretsmanager:UpdateSecret",
          "secretsmanager:UpdateSecretVersionStage",
          "secretsmanager:DeleteSecret",
          "secretsmanager:RotateSecret",
          "secretsmanager:ReplicateSecretToRegions"
        ]
        Resource  = var.jwt.private_key_secret_arn
        Condition = { Null = { "ec2:SourceInstanceArn" = "false" } }
      }
    ]
  })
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
