output "dns_ip_addresses" {
  value = aws_directory_service_directory.this.dns_ip_addresses
}

output "security_group_id" {
  value = aws_directory_service_directory.this.security_group_id
}

# Tasks read the secret when they start, so the arn is only handed out once the value exists.
output "reader_secret_arn" {
  value      = aws_secretsmanager_secret.reader.arn
  depends_on = [aws_secretsmanager_secret_version.reader]
}

output "id" {
  value = aws_directory_service_directory.this.id
}
