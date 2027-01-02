locals {
  services = toset(keys(var.ports))

  # Target group names are limited to 32 characters.
  target_group_service_names = {
    ms-medical-professionals = "ms-medp"
    ms-service-catalog       = "ms-srvc"
    ms-appointments          = "ms-appt"
    ms-payments              = "ms-pay"
    ms-medical-records       = "ms-mrec"
    ms-clinical-orders       = "ms-cord"
  }
}

data "aws_ami" "amazon_linux" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-kernel-*-x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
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

resource "aws_vpc_security_group_ingress_rule" "alb_from_patients" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-patients"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-patients"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_medical_professionals" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-medical-professionals"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-medp"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_service_catalog" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-service-catalog"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-srvc"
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

resource "aws_security_group" "frontend" {
  count = var.frontend_enabled ? 1 : 0

  name        = "${var.name}-frontend-sg"
  description = "Nginx frontend traffic from the internal load balancer"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-frontend-sg"
  }
}

resource "aws_vpc_security_group_egress_rule" "alb_to_frontend" {
  count = var.frontend_enabled ? 1 : 0

  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = aws_security_group.frontend[0].id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-to-frontend"
  }
}

resource "aws_vpc_security_group_ingress_rule" "frontend_from_alb" {
  count = var.frontend_enabled ? 1 : 0

  security_group_id            = aws_security_group.frontend[0].id
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-frontend-from-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "frontend_to_s3" {
  count = var.frontend_enabled ? 1 : 0

  security_group_id = aws_security_group.frontend[0].id
  prefix_list_id    = var.s3_prefix_list_id
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443

  tags = {
    Name = "${var.name}-frontend-to-s3"
  }
}

resource "aws_vpc_security_group_egress_rule" "frontend_to_endpoints" {
  count = var.frontend_enabled ? 1 : 0

  security_group_id            = aws_security_group.frontend[0].id
  referenced_security_group_id = var.endpoints_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-frontend-to-endpoints"
  }
}

resource "aws_vpc_security_group_ingress_rule" "endpoint_from_frontend" {
  count = var.frontend_enabled ? 1 : 0

  security_group_id            = var.endpoints_security_group_id
  referenced_security_group_id = aws_security_group.frontend[0].id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-frontend-endpoint-ingress"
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

  name                 = "${var.name}-${lookup(local.target_group_service_names, each.key, each.key)}-ip-tg"
  port                 = var.ports[each.key]
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.vpc_id
  deregistration_delay = 30

  # MedicalProfessionals and ServiceCatalog report shared Redis and RabbitMQ in their health;
  # liveness keeps an outage there from replacing their instances over and over.
  health_check {
    enabled             = true
    path                = contains(["ms-medical-professionals", "ms-service-catalog", "ms-payments"], each.key) ? "/actuator/health/liveness" : var.health_check_path
    protocol            = "HTTP"
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.name}-${lookup(local.target_group_service_names, each.key, each.key)}-ip-tg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_lb_target_group" "frontend" {
  count = var.frontend_enabled ? 1 : 0

  name                 = "${var.name}-web-tg"
  port                 = 80
  protocol             = "HTTP"
  vpc_id               = var.vpc_id
  deregistration_delay = 30

  health_check {
    enabled             = true
    path                = "/healthz"
    protocol            = "HTTP"
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.name}-web-tg"
  }
}

resource "aws_instance" "frontend" {
  count = var.frontend_enabled ? 1 : 0

  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.frontend_instance_type
  subnet_id                   = var.private_subnet_ids[0]
  associate_public_ip_address = false
  vpc_security_group_ids      = [aws_security_group.frontend[0].id]
  iam_instance_profile        = var.instance_profile_name
  user_data_replace_on_change = true

  lifecycle {
    ignore_changes = [ami]
  }

  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    encrypted   = true
    volume_type = "gp3"

    tags = {
      Name = "${var.name}-frontend-root"
    }
  }

  user_data = templatefile("${path.module}/frontend-bootstrap.sh.tftpl", {
    region          = var.aws_region
    artifact_bucket = var.frontend_artifact_bucket
    artifact_prefix = var.frontend_artifact_prefix
  })

  depends_on = [
    aws_vpc_security_group_egress_rule.frontend_to_s3,
    aws_vpc_security_group_ingress_rule.frontend_from_alb,
  ]

  tags = {
    Name = "${var.name}-frontend-ec2"
  }
}

# Starts the web server again if someone stops it. Terraform reports the drift in the plan.
resource "aws_ec2_instance_state" "frontend" {
  count = var.frontend_enabled ? 1 : 0

  instance_id = aws_instance.frontend[0].id
  state       = "running"
}

resource "aws_lb_target_group_attachment" "frontend" {
  count = var.frontend_enabled ? 1 : 0

  target_group_arn = aws_lb_target_group.frontend[0].arn
  target_id        = aws_instance.frontend[0].id
  port             = 80
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.alb.arn
  port              = 80
  protocol          = "HTTP"

  dynamic "default_action" {
    for_each = var.frontend_enabled ? [aws_lb_target_group.frontend[0].arn] : []
    content {
      type             = "forward"
      target_group_arn = default_action.value
    }
  }

  dynamic "default_action" {
    for_each = var.frontend_enabled ? [] : [true]
    content {
      type = "fixed-response"

      fixed_response {
        content_type = "text/plain"
        message_body = "Not Found"
        status_code  = "404"
      }
    }
  }

  tags = {
    Name = "${var.name}-alb-http"
  }
}

# The directory notices reach MS-Auth through this listener. The API Gateway only reaches port 80 and no rule
# admits another source, so only the function that reads the directory log can call it (MS-Auth also demands a
# shared secret).
resource "aws_lb_listener" "internal_notices" {
  load_balancer_arn = aws_lb.alb.arn
  port              = var.internal_notices_port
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
    Name = "${var.name}-alb-internal-notices"
  }
}

resource "aws_lb_listener_rule" "directory_notices" {
  listener_arn = aws_lb_listener.internal_notices.arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-auth"].arn
  }

  condition {
    path_pattern {
      values = ["/internal/directory-notices"]
    }
  }

  tags = {
    Name = "${var.name}-directory-notices-route"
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

resource "aws_lb_listener_rule" "internal_auth" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 15

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-auth"].arn
  }

  condition {
    path_pattern {
      values = ["/actuator/health"]
    }
  }

  tags = {
    Name = "${var.name}-internal-auth-route"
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

resource "aws_lb_listener_rule" "medical_professionals" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 25

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-medical-professionals"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/medical-professionals/*"]
    }
  }

  tags = {
    Name = "${var.name}-medp-route"
  }
}

resource "aws_lb_listener_rule" "service_catalog" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 26

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-service-catalog"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/services*", "/api/v1/specialties*", "/api/v1/specialists/*", "/api/v1/catalog/*"]
    }
  }

  tags = {
    Name = "${var.name}-srvc-route"
  }
}

resource "aws_lb_listener_rule" "payments" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 28

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-payments"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/payments", "/api/v1/payments/*"]
    }
  }

  tags = {
    Name = "${var.name}-pay-route"
  }
}

# MS-Appointments asks whether payments are up before it requires one.
resource "aws_lb_listener_rule" "payments_health" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 21

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-payments"].arn
  }

  condition {
    path_pattern {
      values = ["/internal/v1/payments-health/actuator/health"]
    }
  }

  transform {
    type = "url-rewrite"

    url_rewrite_config {
      rewrite {
        regex   = "^/internal/v1/payments-health/actuator/health$"
        replace = "/actuator/health"
      }
    }
  }

  tags = {
    Name = "${var.name}-pay-health-route"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_payments" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-payments"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-pay"
  }
}

resource "aws_lb_listener_rule" "appointments" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 27

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-appointments"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/appointments", "/api/v1/appointments/*"]
    }
  }

  tags = {
    Name = "${var.name}-appt-route"
  }
}

resource "aws_lb_listener_rule" "clinical_orders" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 22

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-clinical-orders"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/orders", "/api/v1/orders/*"]
    }
  }

  tags = {
    Name = "${var.name}-cord-route"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_clinical_orders" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-clinical-orders"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-cord"
  }
}

resource "aws_lb_listener_rule" "medical_records" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 29

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend["ms-medical-records"].arn
  }

  condition {
    path_pattern {
      values = ["/api/v1/records", "/api/v1/records/*"]
    }
  }

  tags = {
    Name = "${var.name}-mrec-route"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_medical_records" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-medical-records"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-mrec"
  }
}

# The calls the services make to each other. API Gateway refuses /internal, so only the services reach them.
resource "aws_lb_listener_rule" "internal_services" {
  for_each = {
    ms-patients              = { priority = 16, paths = ["/internal/v1/patients/*"] }
    ms-medical-professionals = { priority = 17, paths = ["/internal/v1/medical-professionals/*"] }
    ms-service-catalog       = { priority = 18, paths = ["/internal/v1/services/*", "/internal/v1/price"] }
    ms-appointments          = { priority = 19, paths = ["/internal/v1/appointments/*"] }
  }

  listener_arn = aws_lb_listener.http.arn
  priority     = each.value.priority

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.backend[each.key].arn
  }

  condition {
    path_pattern {
      values = each.value.paths
    }
  }

  tags = {
    Name = "${var.name}-internal-${each.key}-route"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_appointments" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = var.backend_security_group_ids["ms-appointments"]
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${var.name}-alb-from-appt"
  }
}

resource "aws_lb_listener_rule" "api_not_found" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 30

  action {
    type = "fixed-response"

    fixed_response {
      content_type = "application/json"
      message_body = "{\"error\":\"Not Found\"}"
      status_code  = "404"
    }
  }

  condition {
    path_pattern {
      values = ["/api", "/api/*"]
    }
  }

  tags = {
    Name = "${var.name}-unknown-api-route"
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

        # Patient registration accepts a JSON password payload. The managed
        # body rules can produce false positives for this public endpoint.
        # Keep the managed rules enabled everywhere else on the ALB.
        scope_down_statement {
          not_statement {
            statement {
              byte_match_statement {
                field_to_match {
                  uri_path {}
                }
                positional_constraint = "EXACTLY"
                search_string         = "/api/auth/patients/registration"

                text_transformation {
                  priority = 0
                  type     = "NONE"
                }
              }
            }
          }
        }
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

        scope_down_statement {
          not_statement {
            statement {
              byte_match_statement {
                field_to_match {
                  uri_path {}
                }
                positional_constraint = "EXACTLY"
                search_string         = "/api/auth/patients/registration"

                text_transformation {
                  priority = 0
                  type     = "NONE"
                }
              }
            }
          }
        }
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
    aws_lb_listener_rule.api_not_found,
    aws_lb_target_group_attachment.frontend,
  ]
}
