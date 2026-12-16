# Resources shared by the MedicalProfessionals and ServiceCatalog services: a Redis primary with a
# replica and a RabbitMQ broker. Amazon MQ is not available in the AWS Academy lab, so the broker
# runs on EC2.

data "aws_ami" "amazon_linux" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-kernel-*-x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
}

resource "aws_elasticache_subnet_group" "redis" {
  name       = "${var.name}-redis"
  subnet_ids = var.subnet_ids
}

resource "aws_security_group" "redis" {
  name        = "${var.name}-redis"
  description = "Private Redis for the production services"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-redis-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "redis_from_clients" {
  for_each = var.client_security_group_ids

  security_group_id            = aws_security_group.redis.id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379

  tags = {
    Name = "${var.name}-redis-from-${each.key}"
  }
}

resource "aws_vpc_security_group_egress_rule" "clients_to_redis" {
  for_each = var.client_security_group_ids

  security_group_id            = each.value
  referenced_security_group_id = aws_security_group.redis.id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379

  tags = {
    Name = "${var.name}-${each.key}-to-redis"
  }
}

resource "aws_elasticache_replication_group" "redis" {
  replication_group_id       = "${var.name}-redis"
  description                = "Shared Redis for the production services"
  engine                     = "redis"
  engine_version             = "7.1"
  parameter_group_name       = "default.redis7"
  node_type                  = var.redis_node_type
  num_cache_clusters         = 2
  automatic_failover_enabled = true
  multi_az_enabled           = true
  transit_encryption_enabled = false
  port                       = 6379
  subnet_group_name          = aws_elasticache_subnet_group.redis.name
  security_group_ids         = [aws_security_group.redis.id]

  tags = {
    Name = "${var.name}-redis"
  }
}

resource "aws_vpc_security_group_ingress_rule" "rabbitmq_from_clients" {
  for_each = var.client_security_group_ids

  security_group_id            = var.rabbitmq_security_group_id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 5672
  to_port                      = 5672

  tags = {
    Name = "${var.name}-rabbitmq-from-${each.key}"
  }
}

resource "aws_vpc_security_group_egress_rule" "clients_to_rabbitmq" {
  for_each = var.client_security_group_ids

  security_group_id            = each.value
  referenced_security_group_id = var.rabbitmq_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 5672
  to_port                      = 5672

  tags = {
    Name = "${var.name}-${each.key}-to-rabbitmq"
  }
}

resource "aws_secretsmanager_secret" "rabbitmq" {
  name                    = "${var.name}/rabbitmq"
  recovery_window_in_days = 7

  tags = {
    Name = "${var.name}-rabbitmq"
  }
}

ephemeral "aws_secretsmanager_random_password" "rabbitmq" {
  password_length     = 48
  exclude_punctuation = true
}

resource "aws_secretsmanager_secret_version" "rabbitmq" {
  secret_id = aws_secretsmanager_secret.rabbitmq.id
  secret_string_wo = jsonencode({
    username = "foraf"
    password = ephemeral.aws_secretsmanager_random_password.rabbitmq.random_password
  })
  secret_string_wo_version = 1
}

# A fixed private IP keeps the broker address stable for the Auto Scaling instances that use it.
resource "aws_instance" "rabbitmq" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.rabbitmq_instance_type
  subnet_id                   = var.subnet_ids[0]
  private_ip                  = var.rabbitmq_private_ip
  associate_public_ip_address = false
  vpc_security_group_ids      = [var.rabbitmq_security_group_id]
  iam_instance_profile        = var.instance_profile_name
  user_data_replace_on_change = true

  lifecycle {
    ignore_changes = [ami]
  }

  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    encrypted             = true
    volume_type           = "gp3"
    volume_size           = 20
    delete_on_termination = true

    tags = {
      Name = "${var.name}-rabbitmq-root"
    }
  }

  user_data_base64 = base64encode(templatefile("${path.module}/rabbitmq-bootstrap.sh.tftpl", {
    region     = var.aws_region
    image      = var.rabbitmq_image
    registry   = split("/", var.rabbitmq_image)[0]
    secret_arn = aws_secretsmanager_secret.rabbitmq.arn
  }))

  tags = {
    Name = "${var.name}-rabbitmq"
  }

  depends_on = [aws_secretsmanager_secret_version.rabbitmq]
}
