# Rate limiting of the QA API.
#
# API Gateway throttles the total traffic of a method; it does not count per client or per IP. Every method of
# the stage shares the default limit, and the two sign-in routes have their own, stricter limit so a password
# guessing attack is slowed down. A request over the limit receives HTTP 429.
#
# The sign-in routes need their own resources because the throttling of a method is set by its path, and the
# shared /api/{proxy+} route has a single path for every service. They use the same ALB and integration as that
# route. Only POST (the sign-in itself) and OPTIONS (the browser preflight) are defined; the limit is set on POST
# because API Gateway needs a concrete HTTP method in the path of a method setting. The preflight uses the general limit.
locals {
  sign_in_routes = {
    patients = ["auth", "patients", "login"]
    staff    = ["auth", "staff", "login"]
  }

  sign_in_methods = {
    for pair in setproduct(keys(local.sign_in_routes), ["POST", "OPTIONS"]) :
    "${pair[0]}-${pair[1]}" => { route = pair[0], http_method = pair[1] }
  }
}

resource "aws_api_gateway_resource" "auth" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.api.id
  path_part   = "auth"
}

resource "aws_api_gateway_resource" "auth_patients" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.auth.id
  path_part   = "patients"
}

resource "aws_api_gateway_resource" "auth_staff" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = aws_api_gateway_resource.auth.id
  path_part   = "staff"
}

resource "aws_api_gateway_resource" "login" {
  for_each = {
    patients = aws_api_gateway_resource.auth_patients.id
    staff    = aws_api_gateway_resource.auth_staff.id
  }

  rest_api_id = aws_api_gateway_rest_api.qa.id
  parent_id   = each.value
  path_part   = "login"
}

resource "aws_api_gateway_method" "login" {
  for_each = local.sign_in_methods

  rest_api_id   = aws_api_gateway_rest_api.qa.id
  resource_id   = aws_api_gateway_resource.login[each.value.route].id
  http_method   = each.value.http_method
  authorization = "NONE"
}

resource "aws_api_gateway_integration" "login" {
  for_each = local.sign_in_methods

  rest_api_id             = aws_api_gateway_rest_api.qa.id
  resource_id             = aws_api_gateway_resource.login[each.value.route].id
  http_method             = aws_api_gateway_method.login[each.key].http_method
  integration_http_method = each.value.http_method
  type                    = "HTTP_PROXY"
  connection_type         = "VPC_LINK"
  connection_id           = aws_apigatewayv2_vpc_link.qa.id
  integration_target      = aws_lb.alb.arn
  uri                     = "http://${aws_lb.alb.dns_name}/api/${join("/", local.sign_in_routes[each.value.route])}"

  depends_on = [aws_lb_listener_rule.auth]
}

resource "aws_api_gateway_method_settings" "default" {
  rest_api_id = aws_api_gateway_rest_api.qa.id
  stage_name  = aws_api_gateway_stage.qa.stage_name
  method_path = "*/*"

  settings {
    throttling_rate_limit  = var.throttling_rate_limit
    throttling_burst_limit = var.throttling_burst_limit
  }
}

resource "aws_api_gateway_method_settings" "login" {
  for_each = aws_api_gateway_resource.login

  rest_api_id = aws_api_gateway_rest_api.qa.id
  stage_name  = aws_api_gateway_stage.qa.stage_name
  method_path = "${trimprefix(each.value.path, "/")}/POST"

  settings {
    throttling_rate_limit  = var.login_throttling_rate_limit
    throttling_burst_limit = var.login_throttling_burst_limit
  }

  depends_on = [aws_api_gateway_method_settings.default, aws_api_gateway_method.login]
}
