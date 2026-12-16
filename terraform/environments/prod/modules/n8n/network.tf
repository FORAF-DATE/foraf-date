resource "aws_security_group" "n8n" {
  name        = "${var.name}-n8n"
  description = "Private webhook access to production n8n; public IP is used for outbound internet only"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-n8n-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "webhook_from_patients" {
  security_group_id            = aws_security_group.n8n.id
  referenced_security_group_id = var.ms_patients_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 5678
  to_port                      = 5678

  tags = {
    Name = "${var.name}-n8n-from-patients"
  }
}

resource "aws_vpc_security_group_egress_rule" "n8n_https" {
  security_group_id = aws_security_group.n8n.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443

  tags = {
    Name = "${var.name}-n8n-https-egress"
  }
}

resource "aws_vpc_security_group_egress_rule" "n8n_gmail_smtp" {
  security_group_id = aws_security_group.n8n.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 465
  to_port           = 465

  tags = {
    Name = "${var.name}-n8n-gmail-smtp-egress"
  }
}
