resource "aws_sns_topic" "alerts" {
  name = "${local.name}-alerts"
}

# AWS sends a confirmation message that must be accepted before alerts arrive.
resource "aws_sns_topic_subscription" "alerts_email" {
  count = var.alarm_email == "" ? 0 : 1

  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = var.alarm_email
}

resource "aws_cloudwatch_metric_alarm" "database_storage_low" {
  for_each = local.databases

  alarm_name          = "${local.name}-${each.key}-db-storage-low"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 1
  metric_name         = "FreeStorageSpace"
  namespace           = "AWS/RDS"
  period              = 300
  statistic           = "Average"
  threshold           = 2147483648 # 2 GiB

  dimensions = {
    DBInstanceIdentifier = "${local.name}-${each.key}"
  }

  alarm_actions = [aws_sns_topic.alerts.arn]

  depends_on = [module.database]
}

# The ALB answers 502, 503 or 504 by itself when no task can serve a request.
resource "aws_cloudwatch_metric_alarm" "alb_5xx" {
  count = local.backend_image_tags == null ? 0 : 1

  alarm_name          = "${local.name}-alb-5xx"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "HTTPCode_ELB_5XX_Count"
  namespace           = "AWS/ApplicationELB"
  period              = 300
  statistic           = "Sum"
  threshold           = 10
  treat_missing_data  = "notBreaching"

  dimensions = {
    LoadBalancer = module.ingress[0].alb_arn_suffix
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
}

# ECS replaces a failed backend task. RabbitMQ, Kafka, the web server and n8n are single
# instances, so CloudWatch recovers them: a failed system check moves the instance to healthy
# hardware, and a failed instance check reboots it.
locals {
  standalone_instances = merge(
    local.backend_image_tags == null ? {} : { rabbitmq = module.shared[0].rabbitmq_instance_id, kafka = module.shared[0].kafka_instance_id },
    local.backend_image_tags != null && var.frontend_upload_enabled ? { frontend = module.ingress[0].frontend_instance_id } : {},
    var.n8n_enabled ? { n8n = module.n8n[0].instance_id } : {},
  )
}

resource "aws_cloudwatch_metric_alarm" "standalone_system_recover" {
  for_each = local.standalone_instances

  alarm_name          = "${local.name}-${each.key}-system-recover"
  alarm_description   = "Recovers the ${each.key} instance on healthy hardware when the system status check fails."
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 2
  metric_name         = "StatusCheckFailed_System"
  namespace           = "AWS/EC2"
  period              = 60
  statistic           = "Maximum"
  threshold           = 0
  treat_missing_data  = "missing"

  dimensions = {
    InstanceId = each.value
  }

  alarm_actions = [aws_sns_topic.alerts.arn, "arn:aws:automate:${var.aws_region}:ec2:recover"]
}

resource "aws_cloudwatch_metric_alarm" "standalone_instance_reboot" {
  for_each = local.standalone_instances

  alarm_name          = "${local.name}-${each.key}-instance-reboot"
  alarm_description   = "Reboots the ${each.key} instance when the instance status check keeps failing."
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 3
  metric_name         = "StatusCheckFailed_Instance"
  namespace           = "AWS/EC2"
  period              = 60
  statistic           = "Maximum"
  threshold           = 0
  treat_missing_data  = "missing"

  dimensions = {
    InstanceId = each.value
  }

  alarm_actions = [aws_sns_topic.alerts.arn, "arn:aws:automate:${var.aws_region}:ec2:reboot"]
}
