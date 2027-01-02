# The seven backends on ECS Fargate. ECS reads each secret at start, so no secret value reaches the
# Terraform state.

locals {
  fargate_enabled = local.backend_image_tags != null && var.jwt != null

  fargate_api_origin = local.fargate_enabled ? regex("^https://[^/]+", module.ingress[0].api_base_url) : ""

  fargate_auth_cors     = distinct(concat(var.auth_cors_allowed_origins, [local.fargate_api_origin]))
  fargate_patients_cors = distinct(concat(var.patients_cors_allowed_origins, [local.fargate_api_origin]))

  # A database added to local.databases is not in the state until it is applied, and "terraform console", which the
  # deploy workflow runs before that, fails on a missing key.
  database = {
    for service in keys(local.databases) :
    service => try(module.database.databases[service], { host = "", master_secret_arn = "" })
  }

  fargate_database_url = {
    for service, database in local.database :
    service => "jdbc:postgresql://${database.host}:5432/${local.databases[service]}?sslmode=require"
  }

  directory_dns_addresses = var.enable_directory ? one(module.directory[*].dns_ip_addresses) : []

  fargate_java = { JAVA_TOOL_OPTIONS = "-XX:MaxRAMPercentage=50" }

  # Maximum tasks per service when CPU scaling is on (the minimum is 1). Eight services at two tasks
  # use 16 vCPU. The catalog gRPC calls go through an Application Load
  # Balancer, which balances each call, so a new catalog task receives calls as soon as it is healthy.
  fargate_max_tasks = {
    ms-auth                  = 2
    ms-patients              = 2
    ms-medical-professionals = 2
    ms-service-catalog       = 2
    ms-medical-records       = 2
    ms-clinical-orders       = 2
    ms-appointments          = 2
    ms-payments              = 2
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
      MEDP_DB_HOST                      = local.database["ms-medical-professionals"].host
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
      MEDP_KAFKA_BOOTSTRAP_SERVERS        = local.fargate_enabled ? module.shared[0].kafka_bootstrap_servers : ""
      MEDP_SCHEDULE_EVENTS_ENABLED        = "true"
    })

    ms-service-catalog = merge(local.fargate_java, {
      SRVC_DB_HOST            = local.database["ms-service-catalog"].host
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

    ms-appointments = merge(local.fargate_java, {
      APPT_DB_HOST                 = local.database["ms-appointments"].host
      APPT_DB_PORT                 = "5432"
      APPT_DB_NAME                 = local.databases["ms-appointments"]
      SPRING_DATASOURCE_URL        = local.fargate_database_url["ms-appointments"]
      APPT_PORT                    = tostring(local.backend_ports["ms-appointments"])
      APPT_KAFKA_BOOTSTRAP_SERVERS = local.fargate_enabled ? module.shared[0].kafka_bootstrap_servers : ""
      APPT_RABBITMQ_HOST           = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      APPT_RABBITMQ_PORT           = "5672"
      APPT_JWT_PUBLIC_KEY_B64      = try(var.jwt.public_key_b64, "")
      APPT_JWT_ISSUER              = try(var.jwt.issuer, "")
      APPT_JWT_AUDIENCE            = try(var.jwt.audience, "")
      APPT_AUTH_BASE_URL           = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      APPT_CATALOG_BASE_URL        = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      APPT_MEDP_BASE_URL           = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      APPT_PATIENTS_BASE_URL       = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      # Only the health of MS-Payments is asked for; the load balancer rewrites this path to it.
      APPT_PAYMENTS_BASE_URL = local.fargate_enabled ? "${module.ingress[0].internal_auth_base_url}/internal/v1/payments-health" : ""
      APPT_PAYMENT_REQUIRED  = "true"
    })

    ms-medical-records = merge(local.fargate_java, {
      MREC_DB_HOST               = local.database["ms-medical-records"].host
      MREC_DB_PORT               = "5432"
      MREC_DB_NAME               = local.databases["ms-medical-records"]
      SPRING_DATASOURCE_URL      = local.fargate_database_url["ms-medical-records"]
      MREC_PORT                  = tostring(local.backend_ports["ms-medical-records"])
      MREC_RABBITMQ_HOST         = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      MREC_RABBITMQ_PORT         = "5672"
      MREC_JWT_PUBLIC_KEY_B64    = try(var.jwt.public_key_b64, "")
      MREC_JWT_ISSUER            = try(var.jwt.issuer, "")
      MREC_JWT_AUDIENCE          = try(var.jwt.audience, "")
      MREC_AUTH_BASE_URL         = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      MREC_APPOINTMENTS_BASE_URL = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      MREC_MEDP_BASE_URL         = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
    })

    ms-clinical-orders = merge(local.fargate_java, {
      CORD_DB_HOST                 = local.database["ms-clinical-orders"].host
      CORD_DB_PORT                 = "5432"
      CORD_DB_NAME                 = local.databases["ms-clinical-orders"]
      SPRING_DATASOURCE_URL        = local.fargate_database_url["ms-clinical-orders"]
      CORD_PORT                    = tostring(local.backend_ports["ms-clinical-orders"])
      CORD_RABBITMQ_HOST           = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      CORD_RABBITMQ_PORT           = "5672"
      CORD_KAFKA_BOOTSTRAP_SERVERS = local.fargate_enabled ? module.shared[0].kafka_bootstrap_servers : ""
      CORD_JWT_PUBLIC_KEY_B64      = try(var.jwt.public_key_b64, "")
      CORD_JWT_ISSUER              = try(var.jwt.issuer, "")
      CORD_JWT_AUDIENCE            = try(var.jwt.audience, "")
      CORD_AUTH_BASE_URL           = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      CORD_APPOINTMENTS_BASE_URL   = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      CORD_MEDP_BASE_URL           = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      CORD_PATIENTS_BASE_URL       = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      CORD_S3_BUCKET               = local.orders_bucket
      # The web page the QR of an order opens.
      CORD_VERIFY_BASE_URL = "${local.fargate_api_origin}/qa/verify-order"
      AWS_REGION           = var.aws_region
    })

    ms-payments = merge(local.fargate_java, {
      PAY_PORT                    = tostring(local.backend_ports["ms-payments"])
      PAY_JWT_PUBLIC_KEY_B64      = try(var.jwt.public_key_b64, "")
      PAY_JWT_ISSUER              = try(var.jwt.issuer, "")
      PAY_JWT_AUDIENCE            = try(var.jwt.audience, "")
      PAY_AUTH_BASE_URL           = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      PAY_APPOINTMENTS_BASE_URL   = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      PAY_PATIENTS_BASE_URL       = local.fargate_enabled ? module.ingress[0].internal_auth_base_url : ""
      PAY_CATALOG_GRPC_ADDRESS    = local.fargate_enabled ? module.ingress[0].grpc_address : ""
      PAY_CATALOG_GRPC_CA_B64     = local.fargate_enabled ? module.ingress[0].grpc_ca_certificate_b64 : ""
      PAY_CATALOG_GRPC_AUTHORITY  = local.fargate_enabled ? module.ingress[0].grpc_authority : ""
      PAY_KAFKA_BOOTSTRAP_SERVERS = local.fargate_enabled ? module.shared[0].kafka_bootstrap_servers : ""
      PAY_RABBITMQ_HOST           = local.fargate_enabled ? module.shared[0].rabbitmq_host : ""
      PAY_RABBITMQ_PORT           = "5672"
      PAY_S3_BUCKET               = local.receipts_bucket
      PAY_GATEWAY                 = "stripe"
      AWS_REGION                  = var.aws_region
      # ECS reads the Stripe keys only when a task starts: a new version replaces the task.
      PAY_STRIPE_CREDENTIALS_VERSION = tostring(var.pay_stripe_credentials_version)
    })
  }

  fargate_secrets = {
    ms-auth = merge({
      SPRING_DATASOURCE_USERNAME = "${local.database["ms-auth"].master_secret_arn}:username::"
      SPRING_DATASOURCE_PASSWORD = "${local.database["ms-auth"].master_secret_arn}:password::"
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
      SPRING_DATASOURCE_USERNAME = "${local.database["ms-patients"].master_secret_arn}:username::"
      SPRING_DATASOURCE_PASSWORD = "${local.database["ms-patients"].master_secret_arn}:password::"

      PATIENTS_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:patients::"
      },
      var.n8n_enabled ? {
        PATIENTS_WEBHOOK_TOKEN = "${module.n8n[0].runtime_secret_arn}:patients_webhook_token::"
    } : {})

    ms-medical-professionals = {
      MEDP_DB_USER           = "${local.database["ms-medical-professionals"].master_secret_arn}:username::"
      MEDP_DB_PASSWORD       = "${local.database["ms-medical-professionals"].master_secret_arn}:password::"
      MEDP_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      MEDP_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"

      MEDP_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:medp::"
    }

    ms-service-catalog = {
      SRVC_DB_USER           = "${local.database["ms-service-catalog"].master_secret_arn}:username::"
      SRVC_DB_PASSWORD       = "${local.database["ms-service-catalog"].master_secret_arn}:password::"
      SRVC_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      SRVC_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"

      SRVC_INTERNAL_SHARED_SECRET      = "${aws_secretsmanager_secret.internal.arn}:srvc::"
      SRVC_MEDP_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:medp::"
    }

    ms-appointments = {
      APPT_DB_USER     = "${local.database["ms-appointments"].master_secret_arn}:username::"
      APPT_DB_PASSWORD = "${local.database["ms-appointments"].master_secret_arn}:password::"

      APPT_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      APPT_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"

      SRVC_INTERNAL_SHARED_SECRET     = "${aws_secretsmanager_secret.internal.arn}:srvc::"
      MEDP_INTERNAL_SHARED_SECRET     = "${aws_secretsmanager_secret.internal.arn}:medp::"
      PATIENTS_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:patients::"
      APPT_INTERNAL_SHARED_SECRET     = "${aws_secretsmanager_secret.appointments_internal.arn}:appointments::"
    }

    ms-medical-records = {
      MREC_DB_USER           = "${local.database["ms-medical-records"].master_secret_arn}:username::"
      MREC_DB_PASSWORD       = "${local.database["ms-medical-records"].master_secret_arn}:password::"
      MREC_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      MREC_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"

      APPT_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.appointments_internal.arn}:appointments::"
    }

    ms-clinical-orders = {
      CORD_DB_USER           = "${local.database["ms-clinical-orders"].master_secret_arn}:username::"
      CORD_DB_PASSWORD       = "${local.database["ms-clinical-orders"].master_secret_arn}:password::"
      CORD_RABBITMQ_USER     = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      CORD_RABBITMQ_PASSWORD = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"

      APPT_INTERNAL_SHARED_SECRET     = "${aws_secretsmanager_secret.appointments_internal.arn}:appointments::"
      PATIENTS_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:patients::"
    }

    ms-payments = {
      PAY_RABBITMQ_USER               = "${try(module.shared[0].rabbitmq_secret_arn, "")}:username::"
      PAY_RABBITMQ_PASSWORD           = "${try(module.shared[0].rabbitmq_secret_arn, "")}:password::"
      APPT_INTERNAL_SHARED_SECRET     = "${aws_secretsmanager_secret.appointments_internal.arn}:appointments::"
      PATIENTS_INTERNAL_SHARED_SECRET = "${aws_secretsmanager_secret.internal.arn}:patients::"
      PAY_STRIPE_SECRET_KEY           = "${aws_secretsmanager_secret.stripe.arn}:secret_key::"
      PAY_STRIPE_WEBHOOK_SECRET       = "${aws_secretsmanager_secret.stripe.arn}:webhook_secret::"
    }
  }
}

# The secrets the services present to each other on /internal/v1. ECS reads them when a task starts.
resource "aws_secretsmanager_secret" "internal" {
  name                    = "${local.name}/internal"
  recovery_window_in_days = 0

  tags = {
    Name = "${local.name}-internal"
  }
}

ephemeral "aws_secretsmanager_random_password" "internal" {
  for_each = toset(["patients", "medp", "srvc"])

  password_length     = 48
  exclude_punctuation = true
}

resource "aws_secretsmanager_secret_version" "internal" {
  secret_id = aws_secretsmanager_secret.internal.id
  secret_string_wo = jsonencode({
    for name, password in ephemeral.aws_secretsmanager_random_password.internal : name => password.random_password
  })
  secret_string_wo_version = 1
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
  desired_count            = 2
  autoscaling_max_capacity = lookup(local.fargate_max_tasks, each.key, 0)

  alarm_topic_arn          = aws_sns_topic.alerts.arn
  load_balancer_arn_suffix = module.ingress[0].alb_arn_suffix
  target_group_arn_suffix  = module.ingress[0].target_group_arn_suffixes[each.key]

  grpc_load_balancer_arn_suffix = each.key == "ms-service-catalog" ? module.ingress[0].grpc_load_balancer_arn_suffix : ""
  grpc_target_group_arn_suffix  = each.key == "ms-service-catalog" ? module.ingress[0].grpc_target_group_arn_suffix : ""

  environment = local.fargate_environment[each.key]
  secrets     = local.fargate_secrets[each.key]

  # ms-auth reads its signing key only after the key policy admits requests from this VPC, and the tasks need
  # the value of the internal secrets to start.
  depends_on = [
    aws_secretsmanager_secret_policy.jwt_signing_key,
    aws_secretsmanager_secret_version.internal,
    aws_secretsmanager_secret_version.appointments_internal,
    aws_secretsmanager_secret_version.stripe,
    aws_dynamodb_table.payments,
  ]
}
