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

output "kafka_bootstrap_servers" {
  value = "${aws_instance.kafka.private_ip}:9092"
}

output "kafka_instance_id" {
  value = aws_instance.kafka.id
}

output "rabbitmq_instance_id" {
  value = aws_instance.rabbitmq.id
}

output "redis_security_group_id" {
  value = aws_security_group.redis.id
}
