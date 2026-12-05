resource "aws_security_group" "endpoints" {
  name        = "${var.name}-backend-endpoints"
  description = "Private AWS API endpoints for QA backend services"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-backend-endpoints-sg"
  }
}

resource "aws_vpc_endpoint" "interface" {
  for_each = toset(["ecr.api", "ecr.dkr", "secretsmanager"])

  vpc_id              = var.vpc_id
  service_name        = "com.amazonaws.${var.aws_region}.${each.key}"
  vpc_endpoint_type   = "Interface"
  subnet_ids          = var.subnet_ids
  security_group_ids  = [aws_security_group.endpoints.id]
  private_dns_enabled = true

  tags = {
    Name = "${var.name}-${replace(each.key, ".", "-")}-endpoint"
  }
}

resource "aws_vpc_endpoint" "s3" {
  vpc_id            = var.vpc_id
  service_name      = "com.amazonaws.${var.aws_region}.s3"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [var.route_table_id]

  tags = {
    Name = "${var.name}-backend-s3-endpoint"
  }
}

resource "aws_vpc_security_group_ingress_rule" "endpoint_from_backend" {
  for_each = local.services

  security_group_id            = aws_security_group.endpoints.id
  referenced_security_group_id = var.security_groups[each.key]
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-${each.key}-endpoint-ingress"
  }
}

resource "aws_vpc_security_group_ingress_rule" "endpoint_from_n8n" {
  count = var.webhook_enabled ? 1 : 0

  security_group_id            = aws_security_group.endpoints.id
  referenced_security_group_id = var.n8n_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-n8n-endpoint-ingress"
  }
}

resource "aws_vpc_security_group_egress_rule" "backend_to_endpoint" {
  for_each = local.services

  security_group_id            = var.security_groups[each.key]
  referenced_security_group_id = aws_security_group.endpoints.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-${each.key}-endpoint-egress"
  }
}

resource "aws_vpc_security_group_egress_rule" "backend_to_s3" {
  for_each = local.services

  security_group_id = var.security_groups[each.key]
  prefix_list_id    = aws_vpc_endpoint.s3.prefix_list_id
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443

  tags = {
    Name = "${var.name}-${each.key}-s3-egress"
  }
}

resource "aws_vpc_security_group_ingress_rule" "auth_from_patients" {
  security_group_id            = var.security_groups["ms-auth"]
  referenced_security_group_id = var.security_groups["ms-patients"]
  ip_protocol                  = "tcp"
  from_port                    = var.ports["ms-auth"]
  to_port                      = var.ports["ms-auth"]

  tags = {
    Name = "${var.name}-auth-from-patients"
  }
}

resource "aws_vpc_security_group_egress_rule" "patients_to_auth" {
  security_group_id            = var.security_groups["ms-patients"]
  referenced_security_group_id = var.security_groups["ms-auth"]
  ip_protocol                  = "tcp"
  from_port                    = var.ports["ms-auth"]
  to_port                      = var.ports["ms-auth"]

  tags = {
    Name = "${var.name}-patients-to-auth"
  }
}

resource "aws_vpc_security_group_egress_rule" "patients_to_n8n" {
  count = var.webhook_enabled ? 1 : 0

  security_group_id            = var.security_groups["ms-patients"]
  referenced_security_group_id = var.n8n_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 5678
  to_port                      = 5678

  tags = {
    Name = "${var.name}-patients-to-n8n"
  }
}
