# A notice that stays in the undelivered queue, or a function that keeps failing, means a staff member whose account
# the directory closed may still hold a session until the next audit of MS-Auth.
resource "aws_cloudwatch_metric_alarm" "undelivered_notices" {
  alarm_name          = "${var.name}-directory-notice-undelivered"
  alarm_description   = "A directory notice could not be delivered to MS-Auth and waits in the undelivered queue"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "ApproximateNumberOfMessagesVisible"
  namespace           = "AWS/SQS"
  period              = 300
  statistic           = "Maximum"
  threshold           = 1
  treat_missing_data  = "notBreaching"

  dimensions = {
    QueueName = aws_sqs_queue.undelivered.name
  }

  alarm_actions = [var.alarm_topic_arn]
}

resource "aws_cloudwatch_metric_alarm" "function_errors" {
  alarm_name          = "${var.name}-directory-notice-errors"
  alarm_description   = "The directory notice function failed to read a log batch or to reach MS-Auth"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "Errors"
  namespace           = "AWS/Lambda"
  period              = 300
  statistic           = "Sum"
  threshold           = 1
  treat_missing_data  = "notBreaching"

  dimensions = {
    FunctionName = aws_lambda_function.notice.function_name
  }

  alarm_actions = [var.alarm_topic_arn]
}
