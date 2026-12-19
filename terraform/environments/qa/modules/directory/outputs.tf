output "directory_id" {
  value = aws_directory_service_directory.this.id
}

output "dns_ip_addresses" {
  value = aws_directory_service_directory.this.dns_ip_addresses
}

output "security_group_id" {
  value = aws_directory_service_directory.this.security_group_id
}

output "admin_secret_arn" {
  value = aws_secretsmanager_secret.admin.arn
}
