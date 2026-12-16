output "api_base_url" {
  value = aws_api_gateway_stage.qa.invoke_url
}

output "alb_security_group_id" {
  value = aws_security_group.alb.id
}

output "internal_auth_base_url" {
  value = "http://${aws_lb.alb.dns_name}"
}

output "target_group_arns" {
  value = { for service, target_group in aws_lb_target_group.backend : service => target_group.arn }
}

output "frontend_target_group_arn" {
  value = try(aws_lb_target_group.frontend[0].arn, null)
}

output "grpc_address" {
  value = "${aws_lb.grpc.dns_name}:${var.grpc_port}"
}

output "grpc_target_group_arn" {
  value = aws_lb_target_group.grpc.arn
}

output "frontend_instance_id" {
  value = try(aws_instance.frontend[0].id, null)
}
