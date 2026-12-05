locals {
  services = toset(keys(var.ports))
}

resource "aws_security_group" "alb" {
  name        = "${var.name}-alb-sg"
  description = "HTTP access to the QA load balancer from API Gateway"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-alb-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_http" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = aws_security_group.api_gateway.id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-http-ingress"
  }
}

resource "aws_vpc_security_group_egress_rule" "alb_to_backend" {
  for_each = local.services

  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids[each.key]
  ip_protocol                  = "tcp"
  from_port                    = var.ports[each.key]
  to_port                      = var.ports[each.key]

  tags = {
    Name = "${var.name}-alb-to-${each.key}"
  }
}

resource "aws_vpc_security_group_ingress_rule" "backend_from_alb" {
  for_each = local.services

  security_group_id            = var.backend_security_group_ids[each.key]
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = var.ports[each.key]
  to_port                      = var.ports[each.key]

  tags = {
    Name = "${var.name}-${each.key}-from-alb"
  }
}

resource "aws_lb" "alb" {
  name               = "${var.name}-alb"
  internal           = true
  load_balancer_type = "application"
  security_groups    = [aws_security_group.alb.id]
  subnets            = var.private_subnet_ids

  tags = {
    Name = "${var.name}-alb"
  }
}

resource "aws_lb_target_group" "backend" {
  for_each = local.services

  name                 = "${var.name}-${each.key}-tg"
  port                 = var.ports[each.key]
  protocol             = "HTTP"
  vpc_id               = var.vpc_id
  deregistration_delay = 30

  health_check {
    enabled             = true
    path                = var.health_check_path
    protocol            = "HTTP"
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.name}-${each.key}-tg"
  }
}

resource "aws_lb_target_group_attachment" "backend" {
  for_each = local.services

  target_group_arn = aws_lb_target_group.backend[each.key].arn
  target_id        = var.instance_ids[each.key]
  port             = var.ports[each.key]
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.alb.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = "fixed-response"

    fixed_response {
      content_type = "text/plain"
      message_body = "Not Found"
      status_code  = "404"
    }
  }

  tags = {
    Name = "${var.name}-alb-http"
  }
}

resource "aws_lb_listener_rule" "patients" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-patients"].arn
  }

  condition {
    path_pattern {
      values = ["/api/patients*"]
    }
  }

  tags = {
    Name = "${var.name}-patients-route"
  }
}

resource "aws_lb_listener_rule" "auth" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 20

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-auth"].arn
  }

  condition {
    path_pattern {
      values = ["/api/auth*"]
    }
  }

  tags = {
    Name = "${var.name}-auth-route"
  }
}

resource "aws_wafv2_web_acl" "alb" {
  name  = "${var.name}-alb-waf"
  scope = "REGIONAL"

  default_action {
    allow {}
  }

  rule {
    name     = "AWSManagedRulesCommonRuleSet"
    priority = 1

    override_action {
      none {}
    }

    statement {
      managed_rule_group_statement {
        name        = "AWSManagedRulesCommonRuleSet"
        vendor_name = "AWS"
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${var.name}-common-rules"
      sampled_requests_enabled   = true
    }
  }

  rule {
    name     = "AWSManagedRulesKnownBadInputsRuleSet"
    priority = 2

    override_action {
      none {}
    }

    statement {
      managed_rule_group_statement {
        name        = "AWSManagedRulesKnownBadInputsRuleSet"
        vendor_name = "AWS"
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "${var.name}-known-bad-inputs"
      sampled_requests_enabled   = true
    }
  }

  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = "${var.name}-alb-waf"
    sampled_requests_enabled   = true
  }

  tags = {
    Name = "${var.name}-alb-waf"
  }
}

resource "aws_wafv2_web_acl_association" "alb" {
  resource_arn = aws_lb.alb.arn
  web_acl_arn  = aws_wafv2_web_acl.alb.arn

  depends_on = [
    aws_lb_listener.http,
    aws_lb_listener_rule.patients,
    aws_lb_listener_rule.auth,
  ]
}
