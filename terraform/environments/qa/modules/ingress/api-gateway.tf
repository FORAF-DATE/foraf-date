resource "aws_security_group" "api_gateway" {
  name        = "${var.name}-api-gateway-sg"
  description = "API Gateway VPC link traffic to the internal ALB"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "api_gateway_to_alb" {
  security_group_id            = aws_security_group.api_gateway.id
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80
}

resource "aws_apigatewayv2_vpc_link" "qa" {
  name               = "${var.name}-api-vpc-link"
  security_group_ids = [aws_security_group.api_gateway.id]
  subnet_ids         = var.private_subnet_ids

  depends_on = [aws_vpc_security_group_egress_rule.api_gateway_to_alb]
}

resource "aws_api_gateway_rest_api" "qa" {
  name = "${var.name}-api"

  endpoint_configuration {
    types = ["REGIONAL"]
  }
}

resource "aws_api_gateway_resource" "api" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_rest_api.qa.root_resource_id
  path_part   = "api"
}

resource "aws_api_gateway_resource" "frontend_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_rest_api.qa.root_resource_id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_resource" "proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.api.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "root" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_rest_api.qa.root_resource_id
  http_method   = "ANY"
  authorization = "NONE"
}

resource "aws_api_gateway_method" "frontend_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.frontend_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_method" "proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "root" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_rest_api.qa.root_resource_id
  http_method             = aws_api_gateway_method.root.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/"

  depends_on = [aws_lb_listener.http]
}

resource "aws_api_gateway_integration" "frontend_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.frontend_proxy.id
  http_method             = aws_api_gateway_method.frontend_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/{proxy}"

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener.http]
}

resource "aws_api_gateway_integration" "proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.proxy.id
  http_method             = aws_api_gateway_method.proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/{proxy}"

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [
    aws_lb_listener_rule.auth,
    aws_lb_listener_rule.patients,
    aws_lb_listener_rule.service_catalog,
    aws_lb_listener_rule.api_not_found,
  ]
}

# MedicalProfessionals keeps a server-sent events stream open, so its own proxy streams responses
# instead of buffering them; the other services stay on the shared /api proxy.
resource "aws_api_gateway_resource" "v1" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.api.id
  path_part   = "v1"
}

resource "aws_api_gateway_resource" "medical_professionals" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "medical-professionals"
}

resource "aws_api_gateway_resource" "medical_professionals_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.medical_professionals.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "medical_professionals_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.medical_professionals_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "medical_professionals_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.medical_professionals_proxy.id
  http_method             = aws_api_gateway_method.medical_professionals_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/medical-professionals/{proxy}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener_rule.medical_professionals]
}

# Its own path so the price stream is not buffered; the other catalog price requests go through it too.
resource "aws_api_gateway_resource" "catalog" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "catalog"
}

resource "aws_api_gateway_resource" "catalog_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.catalog.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "catalog_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.catalog_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "catalog_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.catalog_proxy.id
  http_method             = aws_api_gateway_method.catalog_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/catalog/{proxy}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener_rule.service_catalog]
}

# Its own path so the live streams of the appointments are not buffered.
resource "aws_api_gateway_resource" "appointments" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "appointments"
}

resource "aws_api_gateway_resource" "appointments_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.appointments.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "appointments_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.appointments_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "appointments_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.appointments_proxy.id
  http_method             = aws_api_gateway_method.appointments_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/appointments/{proxy}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener_rule.appointments]
}

# Its own path so the live streams of the records are not buffered.
resource "aws_api_gateway_resource" "records" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "records"
}

resource "aws_api_gateway_resource" "records_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.records.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "records_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.records_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "records_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.records_proxy.id
  http_method             = aws_api_gateway_method.records_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/records/{proxy}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener_rule.medical_records]
}

# Its own path so the live streams of the orders are not buffered. An order is issued on the path itself, so it has its
# own method besides the one of the paths below it.
resource "aws_api_gateway_resource" "orders" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "orders"
}

resource "aws_api_gateway_resource" "orders_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.orders.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "orders" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.orders.id
  http_method   = "ANY"
  authorization = "NONE"
}

resource "aws_api_gateway_integration" "orders" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.orders.id
  http_method             = aws_api_gateway_method.orders.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/orders"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  depends_on = [aws_lb_listener_rule.clinical_orders]
}

resource "aws_api_gateway_method" "orders_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.orders_proxy.id
  http_method   = "ANY"
  authorization = "NONE"

  request_parameters = {
    "method.request.path.proxy" = true
  }
}

resource "aws_api_gateway_integration" "orders_proxy" {
  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.orders_proxy.id
  http_method             = aws_api_gateway_method.orders_proxy.http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/v1/orders/{proxy}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  request_parameters = {
    "integration.request.path.proxy" = "method.request.path.proxy"
  }

  depends_on = [aws_lb_listener_rule.clinical_orders]
}

# The two live streams that sit under the shared /api proxy, which buffers and would answer 504. Only the stream paths
# get their own integration: the other requests under these paths keep falling back to /api/{proxy+}.
resource "aws_api_gateway_resource" "services" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.v1.id
  path_part   = "services"
}

resource "aws_api_gateway_resource" "staff_session" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.auth_staff.id
  path_part   = "session"
}

locals {
  streams = {
    services = {
      parent_id = aws_api_gateway_resource.services.id
      path      = "/api/v1/services/stream"
    }
    staff_session = {
      parent_id = aws_api_gateway_resource.staff_session.id
      path      = "/api/auth/staff/session/stream"
    }
  }
}

resource "aws_api_gateway_resource" "stream" {
  for_each = local.streams

  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = each.value.parent_id
  path_part   = "stream"
}

resource "aws_api_gateway_method" "stream" {
  for_each = local.streams

  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.stream[each.key].id
  http_method   = "ANY"
  authorization = "NONE"
}

resource "aws_api_gateway_integration" "stream" {
  for_each = local.streams

  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.stream[each.key].id
  http_method             = aws_api_gateway_method.stream[each.key].http_method
  integration_http_method = "ANY"
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}${each.value.path}"
  response_transfer_mode  = "STREAM"
  timeout_milliseconds    = 900000

  depends_on = [aws_lb_listener_rule.auth, aws_lb_listener_rule.service_catalog]
}

# The paths between services must not be public: without this the frontend proxy would forward them to the
# load balancer.
resource "aws_api_gateway_resource" "internal" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_rest_api.qa.root_resource_id
  path_part   = "internal"
}

resource "aws_api_gateway_resource" "internal_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.internal.id
  path_part   = "{proxy+}"
}

resource "aws_api_gateway_method" "internal_proxy" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.internal_proxy.id
  http_method   = "ANY"
  authorization = "NONE"
}

resource "aws_api_gateway_integration" "internal_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  resource_id = aws_api_gateway_resource.internal_proxy.id
  http_method = aws_api_gateway_method.internal_proxy.http_method
  type        = "MOCK"

  request_templates = {
    "application/json" = jsonencode({ statusCode = 404 })
  }
}

resource "aws_api_gateway_method_response" "internal_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  resource_id = aws_api_gateway_resource.internal_proxy.id
  http_method = aws_api_gateway_method.internal_proxy.http_method
  status_code = "404"
}

resource "aws_api_gateway_integration_response" "internal_proxy" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  resource_id = aws_api_gateway_resource.internal_proxy.id
  http_method = aws_api_gateway_method.internal_proxy.http_method
  status_code = aws_api_gateway_method_response.internal_proxy.status_code

  depends_on = [aws_api_gateway_integration.internal_proxy]
}

resource "aws_api_gateway_deployment" "qa" {
  rest_api_id = aws_api_gateway_rest_api.qa.id

  triggers = {
    redeployment = sha1(jsonencode([
      aws_api_gateway_method.root,
      aws_api_gateway_integration.root,
      aws_api_gateway_resource.frontend_proxy.path,
      aws_api_gateway_method.frontend_proxy,
      aws_api_gateway_integration.frontend_proxy,
      aws_api_gateway_resource.proxy.path,
      aws_api_gateway_method.proxy.authorization,
      aws_api_gateway_integration.proxy,
      aws_api_gateway_resource.medical_professionals_proxy.path,
      aws_api_gateway_method.medical_professionals_proxy,
      aws_api_gateway_integration.medical_professionals_proxy,
      aws_api_gateway_resource.catalog_proxy.path,
      aws_api_gateway_method.catalog_proxy,
      aws_api_gateway_integration.catalog_proxy,
      aws_api_gateway_resource.appointments_proxy.path,
      aws_api_gateway_method.appointments_proxy,
      aws_api_gateway_integration.appointments_proxy,
      aws_api_gateway_resource.records_proxy.path,
      aws_api_gateway_method.records_proxy,
      aws_api_gateway_integration.records_proxy,
      aws_api_gateway_resource.orders_proxy.path,
      aws_api_gateway_method.orders,
      aws_api_gateway_integration.orders,
      aws_api_gateway_method.orders_proxy,
      aws_api_gateway_integration.orders_proxy,
      aws_api_gateway_resource.internal_proxy.path,
      aws_api_gateway_method.internal_proxy,
      aws_api_gateway_integration.internal_proxy,
      aws_api_gateway_integration_response.internal_proxy,
      aws_api_gateway_resource.stream,
      aws_api_gateway_method.stream,
      aws_api_gateway_integration.stream,
      aws_api_gateway_method.login,
      aws_api_gateway_integration.login,
    ]))
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_api_gateway_stage" "qa" {
  rest_api_id   = aws_api_gateway_rest_api.qa.id
  deployment_id = aws_api_gateway_deployment.qa.id
  stage_name    = "qa"
}
