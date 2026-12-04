output "instance_id" {
  value = aws_instance.n8n.id
}

output "private_ip" {
  value = aws_instance.n8n.private_ip
}

output "security_group_id" {
  value = aws_security_group.n8n.id
}

output "runtime_secret_arn" {
  value      = aws_secretsmanager_secret.runtime.arn
  depends_on = [aws_secretsmanager_secret_version.runtime]
}

output "webhook_url" {
  value = "http://${var.private_ip}:5678/webhook/welcome"
}
