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

# Version identifiers only: the secret values are never read into the Terraform state.
data "aws_secretsmanager_secret_versions" "current" {
  for_each = var.secret_ids

  secret_id = each.value
}

# Launch Template for the microservice
resource "aws_launch_template" "this" {
  name          = "${var.name}-${var.service_name}-lt"
  image_id      = data.aws_ami.amazon_linux.id
  instance_type = var.instance_type

  iam_instance_profile {
    name = var.instance_profile_name
  }

  vpc_security_group_ids = [var.security_group_id]

  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  monitoring {
    enabled = true
  }

  block_device_mappings {
    device_name = "/dev/xvda"

    ebs {
      encrypted   = true
      kms_key_id  = var.ebs_kms_key_arn
      volume_type = "gp3"
    }
  }

  user_data = base64encode(templatefile("${path.module}/bootstrap.sh.tftpl", {
    region = var.aws_region
    # A rotated secret changes this text, so the instance that reads it is replaced.
    secret_versions = join(",", [for name, secret in data.aws_secretsmanager_secret_versions.current :
      "${name}=${one([for item in secret.versions : item.version_id if contains(item.version_stages, "AWSCURRENT")])}"
    ])
    service  = var.service_name
    image    = "${var.image_repository_url}@${var.image_digest}"
    registry = split("/", var.image_repository_url)[0]
    port     = var.port
    database = {
      name              = var.database_name
      host              = var.database_host
      port              = var.database_port
      master_secret_arn = var.database_master_secret_arn
    }
    auth_base_url                 = var.service_name == "ms-patients" ? var.auth_base_url : ""
    jwt_private_key_secret_arn    = var.service_name == "ms-auth" ? var.jwt_private_key_secret_arn : ""
    jwt_public_key_b64            = var.jwt_public_key_b64
    jwt_issuer                    = var.jwt_issuer
    jwt_audience                  = var.jwt_audience
    jwt_key_id                    = var.jwt_key_id
    auth_staff_seed_secret_arn    = var.service_name == "ms-auth" ? var.auth_staff_seed_secret_arn : ""
    auth_cors_allowed_origins     = var.auth_cors_allowed_origins
    patients_cors_allowed_origins = var.patients_cors_allowed_origins
    webhook_enabled               = var.service_name == "ms-patients" && var.webhook_enabled
    webhook_url                   = var.service_name == "ms-patients" ? var.webhook_url : ""
    webhook_runtime_secret_arn    = var.service_name == "ms-patients" ? var.webhook_runtime_secret_arn : ""
    webhook_secret_version        = var.service_name == "ms-patients" ? var.webhook_secret_version : 0
    redis_host                    = var.redis_host
    redis_port                    = var.redis_port
    rabbitmq_host                 = var.rabbitmq_host
    rabbitmq_secret_arn           = var.rabbitmq_secret_arn
    internal_base_url             = var.internal_base_url
    grpc_address                  = var.grpc_address
  }))

  tag_specifications {
    resource_type = "instance"
    tags = {
      Name = "${var.name}-${var.service_name}"
    }
  }

  lifecycle {
    create_before_destroy = true
  }
}

# Auto Scaling Group
resource "aws_autoscaling_group" "this" {
  # A prefix keeps the name unique, so create_before_destroy can build the replacement while the
  # previous group still exists (a fixed name fails with AlreadyExists).
  name_prefix               = "${var.name}-${var.service_name}-asg-"
  vpc_zone_identifier       = var.subnet_ids
  desired_capacity          = var.desired_capacity
  min_size                  = var.min_size
  max_size                  = var.max_size
  health_check_type         = var.health_check_type
  health_check_grace_period = var.health_check_grace_period

  target_group_arns = compact([var.target_group_arn, var.grpc_target_group_arn])

  launch_template {
    id      = aws_launch_template.this.id
    version = aws_launch_template.this.latest_version
  }

  # No instance_refresh: the lab role may not start one. scripts/replace-outdated-instances.sh
  # replaces the instances that still run an older launch template after each apply.

  tag {
    key                 = "Name"
    value               = "${var.name}-${var.service_name}"
    propagate_at_launch = true
  }

  tag {
    key                 = "Service"
    value               = var.service_name
    propagate_at_launch = true
  }

  lifecycle {
    create_before_destroy = true
  }
}

# A single instance per service cannot scale, so the alarms notify instead.
resource "aws_cloudwatch_metric_alarm" "cpu_high" {
  alarm_name          = "${var.name}-${var.service_name}-cpu-high"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  metric_name         = "CPUUtilization"
  namespace           = "AWS/EC2"
  period              = 60
  statistic           = "Average"
  threshold           = 80

  dimensions = {
    AutoScalingGroupName = aws_autoscaling_group.this.name
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "instance_down" {
  alarm_name          = "${var.name}-${var.service_name}-instance-down"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  metric_name         = "StatusCheckFailed"
  namespace           = "AWS/EC2"
  period              = 60
  statistic           = "Maximum"
  threshold           = 0
  treat_missing_data  = "breaching"

  dimensions = {
    AutoScalingGroupName = aws_autoscaling_group.this.name
  }

  alarm_actions = [var.alarm_topic_arn]
}
