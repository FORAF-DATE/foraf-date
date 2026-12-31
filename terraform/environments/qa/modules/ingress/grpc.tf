# Internal Application Load Balancer for the gRPC port of MS-ServiceCatalog. gRPC keeps one long HTTP/2
# connection, and a Network Load Balancer balances per connection, so every call of MS-MedicalProfessionals
# reached the same catalog task and a task added by the autoscaling never received any. An Application Load
# Balancer balances each gRPC call, sends nothing to a task that leaves, and gives a stable address while ECS
# replaces tasks. It needs an HTTPS listener: the certificate is created here, imported into ACM, and its public
# part is handed to MS-MedicalProfessionals, which connects with TLS and checks it. Only MS-MedicalProfessionals
# may reach the load balancer, and it may only reach MS-ServiceCatalog.

locals {
  # The name the client checks in the certificate; it is not resolved through DNS (the client connects to the
  # load balancer address and states this name as the authority).
  grpc_authority = "ms-service-catalog.foraf.internal"
}

resource "tls_private_key" "grpc" {
  algorithm = "RSA"
  rsa_bits  = 2048
}

resource "tls_self_signed_cert" "grpc" {
  private_key_pem = tls_private_key.grpc.private_key_pem

  subject {
    common_name  = local.grpc_authority
    organization = "FORAF-DATE"
  }

  dns_names             = [local.grpc_authority]
  validity_period_hours = 87600
  early_renewal_hours   = 720
  allowed_uses          = ["digital_signature", "key_encipherment", "server_auth"]
}

resource "aws_acm_certificate" "grpc" {
  private_key      = tls_private_key.grpc.private_key_pem
  certificate_body = tls_self_signed_cert.grpc.cert_pem

  tags = {
    Name = "${var.name}-grpc"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_security_group" "grpc" {
  name        = "${var.name}-grpc"
  description = "Internal gRPC load balancer of MS-ServiceCatalog"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-grpc-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "grpc_from_medical_professionals" {
  security_group_id            = aws_security_group.grpc.id
  referenced_security_group_id = var.backend_security_group_ids["ms-medical-professionals"]
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-grpc-from-medp"
  }
}

resource "aws_vpc_security_group_egress_rule" "medical_professionals_to_grpc" {
  security_group_id            = var.backend_security_group_ids["ms-medical-professionals"]
  referenced_security_group_id = aws_security_group.grpc.id
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-medp-to-grpc"
  }
}

resource "aws_vpc_security_group_egress_rule" "grpc_to_service_catalog" {
  security_group_id            = aws_security_group.grpc.id
  referenced_security_group_id = var.backend_security_group_ids["ms-service-catalog"]
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-grpc-to-srvc"
  }
}

resource "aws_vpc_security_group_ingress_rule" "service_catalog_from_grpc" {
  security_group_id            = var.backend_security_group_ids["ms-service-catalog"]
  referenced_security_group_id = aws_security_group.grpc.id
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-srvc-from-grpc"
  }
}

resource "aws_vpc_security_group_ingress_rule" "grpc_from_payments" {
  security_group_id            = aws_security_group.grpc.id
  referenced_security_group_id = var.backend_security_group_ids["ms-payments"]
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-grpc-from-pay"
  }
}

resource "aws_vpc_security_group_egress_rule" "payments_to_grpc" {
  security_group_id            = var.backend_security_group_ids["ms-payments"]
  referenced_security_group_id = aws_security_group.grpc.id
  ip_protocol                  = "tcp"
  from_port                    = var.grpc_port
  to_port                      = var.grpc_port

  tags = {
    Name = "${var.name}-pay-to-grpc"
  }
}

resource "aws_lb" "grpc" {
  name               = "${var.name}-grpc"
  internal           = true
  load_balancer_type = "application"
  security_groups    = [aws_security_group.grpc.id]
  subnets            = var.private_subnet_ids

  tags = {
    Name = "${var.name}-grpc"
  }
}

resource "aws_lb_target_group" "grpc" {
  name                 = "${var.name}-ms-srvc-grpc-h2-tg"
  port                 = var.grpc_port
  protocol             = "HTTP"
  protocol_version     = "GRPC"
  target_type          = "ip"
  vpc_id               = var.vpc_id
  deregistration_delay = 30

  # The health check is a gRPC call to the path AWS uses by default. The server does not know it and answers
  # UNIMPLEMENTED (checked against a gRPC server); any gRPC status means the server answered.
  health_check {
    protocol            = "HTTP"
    path                = "/AWS.ALB/healthcheck"
    matcher             = "0-99"
    interval            = 30
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.name}-ms-srvc-grpc-h2-tg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_lb_listener" "grpc" {
  load_balancer_arn = aws_lb.grpc.arn
  port              = var.grpc_port
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = aws_acm_certificate.grpc.arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.grpc.arn
  }
}
