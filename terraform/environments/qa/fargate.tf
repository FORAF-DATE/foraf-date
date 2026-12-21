# The four backends on ECS Fargate. ECS reads each secret at start, so no secret value reaches the
# Terraform state.

locals {
  fargate_enabled = local.backend_image_tags != null && var.jwt != null

  fargate_api_origin = local.fargate_enabled ? regex("^https://[^/]+", module.ingress[0].api_base_url) : ""

  fargate_auth_cors     = distinct(concat(var.auth_cors_allowed_origins, [local.fargate_api_origin]))
  fargate_patients_cors = distinct(concat(var.patients_cors_allowed_origins, [local.fargate_api_origin]))

  fargate_database_url = {
    for service, database in module.database.databases :
    service => "jdbc:postgresql://${database.host}:5432/${local.databases[service]}?sslmode=require"
  }

  directory_dns_addresses = var.enable_directory ? one(module.directory[*].dns_ip_addresses) : []

  fargate_java = { JAVA_TOOL_OPTIONS = "-XX:MaxRAMPercentage=50" }

  # Maximum tasks per service when CPU scaling is on (the minimum is 1). Four services at two tasks
  # use 8 vCPU, the same as the fixed design. The catalog gRPC calls go through an Application Load
  # Balancer, which balances each call, so a new catalog task receives calls as soon as it is healthy.
  fargate_max_tasks = {
    ms-auth                  = 2
    ms-patients              = 2
    ms-medical-professionals = 2
    ms-service-catalog       = 2
  }


  fargate_environment = {
    ms-auth = merge(local.fargate_java, {
      SPRING_DATASOURCE_URL     = local.fargate_database_url["ms-auth"]
      AUTH_JWT_PUBLIC_KEY_B64   = try(var.jwt.public_key_b64, "")
      AUTH_JWT_ISSUER           = try(var.jwt.issuer, "")
      AUTH_JWT_AUDIENCE         = try(var.jwt.audience, "")
      AUTH_JWT_KEY_ID           = try(var.jwt.key_id, "")
      AUTH_COOKIE_SECURE        = "true"
      AUTH_CORS_ALLOWED_ORIGINS = join(",", local.fargate_auth_cors)
      # Staff sign in against the directory; without it staff cannot sign in.
      AUTH_LDAP_URLS = join(",", [for address in local.directory_dns_addresses : "ldap://${address}:389"])
    })

    ms-patients = merge(local.fargate_java, {
      SPRING_DATASOURCE_URL         = local.fargate_database_url["ms-patients"]
      PATIENTS_JWT_PUBLIC_KEY_B64   = try(var.jwt.public_key_b64, "")
      PATIENTS_JWT_ISSUER           = try(var.jwt.issuer, "")
      PATIENTS_JWT_AUDIENCE         = try(var.jwt.audience, "")
      PATIENTS_JWT_KEY_ID           = try(var.jwt.key_id, "")
      PATIENTS_PORT                 = tostring(local.backend_ports["ms-patients"])
      PATIENTS_AUTH_BASE_URL        = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      PATIENTS_CORS_ALLOWED_ORIGINS = join(",", local.fargate_patients_cors)
      PATIENTS_WEBHOOK_ENABLED      = tostring(var.n8n_enabled)
      PATIENTS_WEBHOOK_URL          = var.n8n_enabled ? module.n8n[0].webhook_url : ""
      # ECS reads the webhook token from Secrets Manager only when a task starts, and the token
      # is regenerated whenever this version changes. Carrying the version here replaces the tasks
      # together with n8n so both keep the same token.
      PATIENTS_WEBHOOK_TOKEN_VERSION = var.n8n_enabled ? tostring(var.n8n_credentials_version) : ""
    })

    ms-medical-professionals = merge(local.fargate_java, {
      MEDP_DB_HOST                      = module.database.databases["ms-medical-professionals"].host
      MEDP_DB_PORT                      = "5432"
      MEDP_DB_NAME                      = local.databases["ms-medical-professionals"]
      SPRING_DATASOURCE_URL             = local.fargate_database_url["ms-medical-professionals"]
      MEDP_REDIS_HOST                   = local.fargate_enabled ? module.shared[0].redis_host : ""
      MEDP_REDIS_PORT                   = local.fargate_enabled ? tostring(module.shared[0].redis_port) : ""
      MEDP_RABBITMQ_HOST                = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      MEDP_RABBITMQ_PORT                = "5672"
      MEDP_JWT_PUBLIC_KEY_B64           = try(var.jwt.public_key_b64, "")
      MEDP_JWT_ISSUER                   = try(var.jwt.issuer, "")
      MEDP_JWT_AUDIENCE                 = try(var.jwt.audience, "")
      MEDP_AUTH_BASE_URL                = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      MEDP_SERVICE_CATALOG_BASE_URL     = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      MEDP_SERVICE_CATALOG_GRPC_ADDRESS = local.fargate_enabled ? module.ingress[0].grpc_address : ""
      # The gRPC load balancer uses a certificate created in Terraform; the client trusts it and checks this name.
      MEDP_SERVICE_CATALOG_GRPC_CA_B64    = local.fargate_enabled ? module.ingress[0].grpc_ca_certificate_b64 : ""
      MEDP_SERVICE_CATALOG_GRPC_AUTHORITY = local.fargate_enabled ? module.ingress[0].grpc_authority : ""
    })

    ms-service-catalog = merge(local.fargate_java, {
      SRVC_DB_HOST            = module.database.databases["ms-service-catalog"].host
      SRVC_DB_PORT            = "5432"
      SRVC_DB_NAME            = local.databases["ms-service-catalog"]
      SPRING_DATASOURCE_URL   = local.fargate_database_url["ms-service-catalog"]
      SRVC_REDIS_HOST         = local.fargate_enabled ? module.shared[0].redis_host : ""
      SRVC_REDIS_PORT         = local.fargate_enabled ? tostring(module.shared[0].redis_port) : ""
      SRVC_RABBITMQ_HOST      = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      SRVC_RABBITMQ_PORT      = "5672"
      SRVC_JWT_PUBLIC_KEY_B64 = try(var.jwt.public_key_b64, "")
      SRVC_JWT_ISSUER         = try(var.jwt.issuer, "")
      SRVC_JWT_AUDIENCE       = try(var.jwt.audience, "")
      SRVC_AUTH_BASE_URL      = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      SRVC_MEDP_BASE_URL      = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
    })
  }

  fargate_secrets = {
    ms-auth = merge({
      SPRING_DATASOURCE_USERNAME = "${module.database.databases["ms-auth"].master_secret_arn}:username::"
      SPRING_DATASOURCE_PASSWORD = "${module.database.databases["ms-auth"].master_secret_arn}:password::"
      AUTH_JWT_PRIVATE_KEY_B64   = try(var.jwt.private_key_secret_arn, "")
      },
      # The read-only directory account and the secret of the directory notices; without them MS-Auth neither
      # audits the directory nor accepts notices.
      var.enable_directory && local.fargate_enabled ? {
        AUTH_LDAP_SERVICE_USERNAME  = "${module.directory[0].reader_secret_arn}:username::"
        AUTH_LDAP_SERVICE_PASSWORD  = "${module.directory[0].reader_secret_arn}:password::"
        AUTH_INTERNAL_SHARED_SECRET = "${module.directory_events[0].notice_secret_arn}:secret::"
    } : {})

    ms-patients = merge({
      SPRING_DATASOURCE_USERNAME = "${module.database.databases["ms-patients"].master_secret_arn}:username::"
      SPRING_DATASOURCE_PASSWORD = "${module.database.databases["ms-patients"].master_secret_arn}:password::"
      },
      var.n8n_enabled ? {
        PATIENTS_WEBHOOK_TOKEN = "${module.n8n[0].runtime_secret_arn}:patients_webhook_token::"
    } : {})

    ms-medical-professionals = {
      MEDP_DB_USER           = "${module.database.databases["ms-medical-professionals"].master_secret_arn}:username::"
      MEDP_DB_PASSWORD       = "${module.database.databases["ms-medical-professionals"].master_secret_arn}:password::"
      MEDP_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      MEDP_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"
    }

    ms-service-catalog = {
      SRVC_DB_USER           = "${module.database.databases["ms-service-catalog"].master_secret_arn}:username::"
      SRVC_DB_PASSWORD       = "${module.database.databases["ms-service-catalog"].master_secret_arn}:password::"
      SRVC_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      SRVC_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"
    }
  }
}

resource "aws_ecs_cluster" "backend" {
  count = local.fargate_enabled ? 1 : 0

  name = "${local.name}-fargate"
}

module "fargate_service" {
  source = "./modules/fargate-service"

  for_each = local.fargate_enabled ? local.backend_ports : {}

  name         = local.name
  service_name = each.key
  cluster_arn  = aws_ecs_cluster.backend[0].arn
  cluster_name = aws_ecs_cluster.backend[0].name
  port         = each.value
  grpc_port    = each.key == "ms-service-catalog" ? 9093 : 0
  image        = "${aws_ecr_repository.backend[each.key].repository_url}@${data.aws_ecr_image.backend[each.key].image_digest}"
  role_arn     = local.frontend_artifact_reader_arn

  subnet_ids            = module.network.application_subnet_ids
  security_group_id     = module.network.application_security_group_ids[each.key]
  target_group_arn      = module.ingress[0].target_group_arns[each.key]
  grpc_target_group_arn = each.key == "ms-service-catalog" ? module.ingress[0].grpc_target_group_arn : ""

  routing_ready            = module.ingress[0].routing_ready
  autoscaling_max_capacity = lookup(local.fargate_max_tasks, each.key, 0)

  alarm_topic_arn          = aws_sns_topic.alerts.arn
  load_balancer_arn_suffix = module.ingress[0].alb_arn_suffix
  target_group_arn_suffix  = module.ingress[0].target_group_arn_suffixes[each.key]

  grpc_load_balancer_arn_suffix = each.key == "ms-service-catalog" ? module.ingress[0].grpc_load_balancer_arn_suffix : ""
  grpc_target_group_arn_suffix  = each.key == "ms-service-catalog" ? module.ingress[0].grpc_target_group_arn_suffix : ""

  environment = local.fargate_environment[each.key]
  secrets     = local.fargate_secrets[each.key]

  # ms-auth reads its signing key only after the key policy admits requests from this VPC.
  depends_on = [aws_secretsmanager_secret_policy.jwt_signing_key]
}
