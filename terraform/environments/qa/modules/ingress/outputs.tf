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

# Public certificate the gRPC client trusts, Base64 encoded, and the name it checks in it.
output "grpc_ca_certificate_b64" {
  value = base64encode(tls_self_signed_cert.grpc.cert_pem)
}

output "grpc_authority" {
  value = local.grpc_authority
}

output "grpc_target_group_arn" {
  value = aws_lb_target_group.grpc.arn
}

output "frontend_instance_id" {
  value = try(aws_instance.frontend[0].id, null)
}

output "alb_arn_suffix" {
  value = aws_lb.alb.arn_suffix
}

output "target_group_arn_suffixes" {
  value = { for service, target_group in aws_lb_target_group.backend : service => target_group.arn_suffix }
}

output "grpc_load_balancer_arn_suffix" {
  value = aws_lb.grpc.arn_suffix
}

output "grpc_target_group_arn_suffix" {
  value = aws_lb_target_group.grpc.arn_suffix
}

# Listener rules and the gRPC listener: ECS rejects a target group that nothing routes to yet.
output "routing_ready" {
  value = [
    aws_lb_listener_rule.patients.arn,
    aws_lb_listener_rule.internal_auth.arn,
    aws_lb_listener_rule.auth.arn,
    aws_lb_listener_rule.medical_professionals.arn,
    aws_lb_listener_rule.service_catalog.arn,
    aws_lb_listener_rule.clinical_orders.arn,
    aws_lb_listener.grpc.arn,
  ]
}

output "internal_notices_url" {
  value = "http://${aws_lb.alb.dns_name}:${var.internal_notices_port}/internal/directory-notices"
}

output "internal_notices_port" {
  value = var.internal_notices_port
}
