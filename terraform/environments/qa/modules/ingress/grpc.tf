# Internal Network Load Balancer for the gRPC port of MS-ServiceCatalog: a stable address while ECS
# replaces the task. The application load balancer cannot do it without an HTTPS listener. Only
# MS-MedicalProfessionals may reach it, and it may only reach MS-ServiceCatalog.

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

resource "aws_lb" "grpc" {
  name               = "${var.name}-grpc"
  internal           = true
  load_balancer_type = "network"
  security_groups    = [aws_security_group.grpc.id]
  subnets            = var.private_subnet_ids

  # One catalog instance serves callers from both availability zones.
  enable_cross_zone_load_balancing = true

  tags = {
    Name = "${var.name}-grpc"
  }
}

resource "aws_lb_target_group" "grpc" {
  name                 = "${var.name}-ms-srvc-grpc-ip-tg"
  port                 = var.grpc_port
  protocol             = "TCP"
  target_type          = "ip"
  vpc_id               = var.vpc_id
  deregistration_delay = 30

  health_check {
    protocol            = "TCP"
    interval            = 30
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.name}-ms-srvc-grpc-ip-tg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_lb_listener" "grpc" {
  load_balancer_arn = aws_lb.grpc.arn
  port              = var.grpc_port
  protocol          = "TCP"

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.grpc.arn
  }
}
