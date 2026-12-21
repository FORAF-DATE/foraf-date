# Tasks read the secret when they start, so the arn is only handed out once the value exists.
output "notice_secret_arn" {
  value      = aws_secretsmanager_secret.notice.arn
  depends_on = [aws_secretsmanager_secret_version.notice]
}
