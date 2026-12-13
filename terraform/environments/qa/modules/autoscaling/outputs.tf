output "autoscaling_group_name" {
  description = "Auto Scaling Group name"
  value       = aws_autoscaling_group.this.name
}

output "autoscaling_group_arn" {
  description = "Auto Scaling Group ARN"
  value       = aws_autoscaling_group.this.arn
}

output "launch_template_id" {
  description = "Launch Template ID"
  value       = aws_launch_template.this.id
}

output "launch_template_name" {
  description = "Launch Template name"
  value       = aws_launch_template.this.name
}

output "launch_template_latest_version" {
  description = "Launch Template version that the instances must run"
  value       = aws_launch_template.this.latest_version
}

output "cpu_alarm_arn" {
  description = "ARN of the CPU scaling policy"
  value       = aws_autoscaling_policy.cpu_target_tracking.arn
}