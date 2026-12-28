variable "name" {
  description = "Prefix for resource names"
  type        = string
}

variable "aws_region" {
  description = "AWS region"
  type        = string
}

variable "vpc_id" {
  description = "VPC ID"
  type        = string
}

variable "subnet_ids" {
  description = "Private application subnet IDs"
  type        = list(string)
}

variable "client_security_group_ids" {
  description = "Security groups of the services that use Redis and RabbitMQ, by service name"
  type        = map(string)
}

variable "redis_node_type" {
  description = "ElastiCache node type"
  type        = string
  default     = "cache.t3.micro"
}

variable "rabbitmq_security_group_id" {
  description = "Security group of the RabbitMQ instance"
  type        = string
}

variable "rabbitmq_private_ip" {
  description = "Fixed private IP of the RabbitMQ instance, inside the first application subnet"
  type        = string
}

variable "rabbitmq_instance_type" {
  description = "EC2 type of the RabbitMQ instance"
  type        = string
  default     = "t3.micro"
}

variable "rabbitmq_image" {
  description = "RabbitMQ image in ECR, pinned by digest"
  type        = string
}

variable "kafka_client_security_group_ids" {
  description = "Security groups of the services that use Kafka, by service name"
  type        = map(string)
}

variable "kafka_security_group_id" {
  description = "Security group of the Kafka instance"
  type        = string
}

variable "kafka_private_ip" {
  description = "Fixed private IP of the Kafka instance, inside the first application subnet"
  type        = string
}

variable "kafka_instance_type" {
  description = "EC2 type of the Kafka instance; it needs about 2 GiB"
  type        = string
  default     = "t3.small"
}

variable "kafka_image" {
  description = "Kafka image in ECR, pinned by digest"
  type        = string
}

variable "instance_profile_name" {
  description = "Existing instance profile with access to ECR and Secrets Manager"
  type        = string
}
