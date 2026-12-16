output "redis_host" {
  value = aws_elasticache_replication_group.redis.primary_endpoint_address
}

output "redis_port" {
  value = aws_elasticache_replication_group.redis.port
}

output "rabbitmq_host" {
  value = aws_instance.rabbitmq.private_ip
}

output "rabbitmq_secret_arn" {
  value = aws_secretsmanager_secret.rabbitmq.arn
}
