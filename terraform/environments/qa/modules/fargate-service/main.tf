# One backend on ECS Fargate. The target groups belong to the ingress module; the service only
# registers its tasks in them. Secrets are read by ECS at start, so they never reach the state.

data "aws_region" "current" {}

# ECS rejects a target group that no listener rule uses yet, so the service waits for the routing.
resource "terraform_data" "routing_ready" {
  input = var.routing_ready
}

resource "aws_cloudwatch_log_group" "this" {
  name              = "/ecs/${var.name}-${var.service_name}"
  retention_in_days = 7
}

resource "aws_ecs_task_definition" "this" {
  family                   = "${var.name}-${var.service_name}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = var.cpu
  memory                   = var.memory
  execution_role_arn       = var.role_arn
  task_role_arn            = var.role_arn

  container_definitions = jsonencode([
    {
      name      = var.service_name
      image     = var.image
      essential = true

      portMappings = concat(
        [{ containerPort = var.port, protocol = "tcp" }],
        var.grpc_port > 0 ? [{ containerPort = var.grpc_port, protocol = "tcp" }] : []
      )

      environment = [for key, value in var.environment : { name = key, value = value }]
      secrets     = [for key, value in var.secrets : { name = key, valueFrom = value }]

      logConfiguration = {
        logDriver = "awslogs"
        options = {
          awslogs-group         = aws_cloudwatch_log_group.this.name
          awslogs-region        = data.aws_region.current.region
          awslogs-stream-prefix = var.service_name
        }
      }
    }
  ])
}

resource "aws_ecs_service" "this" {
  name                              = var.service_name
  cluster                           = var.cluster_arn
  task_definition                   = aws_ecs_task_definition.this.arn
  desired_count                     = var.desired_count
  launch_type                       = "FARGATE"
  health_check_grace_period_seconds = var.health_check_grace_period
  # Rolling update: the new task starts and becomes healthy before the old one stops, so the service keeps
  # answering. With a single task the old limits (50 and 150) left no room for a second one and the
  # deployment never progressed, because ECS rounds the minimum up and the maximum down.
  deployment_minimum_healthy_percent = 100
  deployment_maximum_percent         = 200

  network_configuration {
    subnets          = var.subnet_ids
    security_groups  = [var.security_group_id]
    assign_public_ip = false
  }

  load_balancer {
    target_group_arn = var.target_group_arn
    container_name   = var.service_name
    container_port   = var.port
  }

  dynamic "load_balancer" {
    # Decided by the port, which is known when planning, because the target group may be replaced.
    for_each = var.grpc_port > 0 ? [1] : []

    content {
      target_group_arn = var.grpc_target_group_arn
      container_name   = var.service_name
      container_port   = var.grpc_port
    }
  }

  # Application Auto Scaling changes the task count, so Terraform must not set it back. The value
  # above only applies when the service is created.
  lifecycle {
    ignore_changes = [desired_count]
  }

  depends_on = [terraform_data.routing_ready]
}
