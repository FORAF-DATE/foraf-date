locals {
  # Tasks that should always be healthy: the scaling minimum, or the fixed count.
  expected_tasks = var.autoscaling_max_capacity > 0 ? var.autoscaling_min_capacity : var.desired_count
}

# Scaling changes the number of tasks, so no alarm depends on a task count except `degraded`: every
# alarm notifies the topic. Container Insights is off, so a task that is down is read from the target groups: a target
# that is not healthy means the task is stopped, still starting or failing its health check.

resource "aws_cloudwatch_metric_alarm" "cpu_high" {
  alarm_name          = "${var.name}-${var.service_name}-cpu-high"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  metric_name         = "CPUUtilization"
  namespace           = "AWS/ECS"
  period              = 60
  statistic           = "Average"
  threshold           = 80

  dimensions = {
    ClusterName = var.cluster_name
    ServiceName = aws_ecs_service.this.name
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "memory_high" {
  alarm_name          = "${var.name}-${var.service_name}-memory-high"
  comparison_operator = "GreaterThanThreshold"
  evaluation_periods  = 5
  metric_name         = "MemoryUtilization"
  namespace           = "AWS/ECS"
  period              = 60
  statistic           = "Average"
  threshold           = 85

  dimensions = {
    ClusterName = var.cluster_name
    ServiceName = aws_ecs_service.this.name
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "no_healthy_task" {
  alarm_name          = "${var.name}-${var.service_name}-no-healthy-task"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 3
  metric_name         = "HealthyHostCount"
  namespace           = "AWS/ApplicationELB"
  period              = 60
  statistic           = "Minimum"
  threshold           = 1
  treat_missing_data  = "breaching"

  dimensions = {
    LoadBalancer = var.load_balancer_arn_suffix
    TargetGroup  = var.target_group_arn_suffix
  }

  alarm_actions = [var.alarm_topic_arn]
}

# One task left: the service still answers but has no spare. Five minutes keep a normal rolling
# deployment, which replaces one task at a time, from raising it. With scaling on, the threshold is the
# scaling minimum, so a service that scaled in on purpose does not alarm; with a minimum of 1 it
# would only repeat the no-healthy-task alarm, so it is not created.
resource "aws_cloudwatch_metric_alarm" "degraded" {
  count = local.expected_tasks > 1 ? 1 : 0

  alarm_name          = "${var.name}-${var.service_name}-degraded"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 5
  metric_name         = "HealthyHostCount"
  namespace           = "AWS/ApplicationELB"
  period              = 60
  statistic           = "Minimum"
  threshold           = local.expected_tasks
  treat_missing_data  = "breaching"

  dimensions = {
    LoadBalancer = var.load_balancer_arn_suffix
    TargetGroup  = var.target_group_arn_suffix
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "target_5xx" {
  alarm_name          = "${var.name}-${var.service_name}-5xx"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "HTTPCode_Target_5XX_Count"
  namespace           = "AWS/ApplicationELB"
  period              = 300
  statistic           = "Sum"
  threshold           = 10
  treat_missing_data  = "notBreaching"

  dimensions = {
    LoadBalancer = var.load_balancer_arn_suffix
    TargetGroup  = var.target_group_arn_suffix
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "no_healthy_grpc_task" {
  count = var.grpc_target_group_arn == "" ? 0 : 1

  alarm_name          = "${var.name}-${var.service_name}-no-healthy-grpc-task"
  comparison_operator = "LessThanThreshold"
  evaluation_periods  = 3
  metric_name         = "HealthyHostCount"
  namespace           = "AWS/NetworkELB"
  period              = 60
  statistic           = "Minimum"
  threshold           = 1
  treat_missing_data  = "breaching"

  dimensions = {
    LoadBalancer = var.grpc_load_balancer_arn_suffix
    TargetGroup  = var.grpc_target_group_arn_suffix
  }

  alarm_actions = [var.alarm_topic_arn]
}
