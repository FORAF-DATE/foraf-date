output "redis_host" {
  value = aws_elasticache_cluster.redis.cache_nodes[0].address
}

output "redis_port" {
  value = aws_elasticache_cluster.redis.cache_nodes[0].port
}

output "rabbitmq_host" {
  value = aws_instance.rabbitmq.private_ip
}

output "rabbitmq_secret_arn" {
  value = aws_secretsmanager_secret.rabbitmq.arn
}

output "rabbitmq_instance_id" {
  value = aws_instance.rabbitmq.id
}
