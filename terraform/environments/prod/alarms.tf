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
