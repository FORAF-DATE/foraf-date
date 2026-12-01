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

resource "aws_iam_role" "backend" {
  for_each = local.services

  name = "${var.name}-${each.key}-ec2"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRole"
      Principal = { Service = "ec2.amazonaws.com" }
    }]
  })

  tags = {
    Name = "${var.name}-${each.key}-ec2-role"
  }
}

resource "aws_iam_role_policy" "backend" {
  for_each = local.services

  name = "${var.name}-${each.key}-runtime"
  role = aws_iam_role.backend[each.key].name

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = "ecr:GetAuthorizationToken"
        Resource = "*"
      },
      {
        Effect   = "Allow"
        Action   = ["ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer"]
        Resource = var.repositories[each.key].arn
      },
      {
        Effect = "Allow"
        Action = "secretsmanager:GetSecretValue"
        Resource = [
          var.databases[each.key].master_secret_arn,
          aws_secretsmanager_secret.auth_key.arn,
        ]
      },
    ]
  })
}

resource "aws_iam_instance_profile" "backend" {
  for_each = local.services

  name = "${var.name}-${each.key}-ec2"
  role = aws_iam_role.backend[each.key].name

  tags = {
    Name = "${var.name}-${each.key}-ec2-profile"
  }
}
