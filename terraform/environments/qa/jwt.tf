# Replaces the initial policy set by configure-qa-jwt.sh, which keeps every EC2
# instance out. All backends share LabRole and ms-auth has no fixed address, so the key is
# limited to requests that come through this VPC (EC2 and Fargate alike) and no instance can
# change the secret.
resource "aws_secretsmanager_secret_policy" "jwt_signing_key" {
  count = var.jwt != null ? 1 : 0

  secret_arn          = var.jwt.private_key_secret_arn
  block_public_policy = true

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "DenySigningKeyReadOutsideVpc"
        Effect    = "Deny"
        Principal = "*"
        Action    = "secretsmanager:GetSecretValue"
        Resource  = var.jwt.private_key_secret_arn
        Condition = { StringNotEquals = { "aws:SourceVpc" = module.network.vpc_id } }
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
