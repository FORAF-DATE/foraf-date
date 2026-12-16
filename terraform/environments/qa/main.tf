locals {
  name = "foraf-date-qa"

  databases = {
    ms-auth     = "ms_auth"
    ms-patients = "ms_patients"

    ms-medical-professionals = "ms_medp"
    ms-service-catalog       = "ms_srvc"
  }

  backend_ports = {
    ms-auth     = 8080
    ms-patients = 8081

    ms-medical-professionals = 8082
    ms-service-catalog       = 8083
  }

  # Services that use the shared Redis node and RabbitMQ broker.
  messaging_services = toset(["ms-medical-professionals", "ms-service-catalog"])

  rabbitmq_image_tag = "3.13-alpine"

  backend_image_tags = var.backend_image_tags != null ? var.backend_image_tags : (
    var.backend_image_tag == null ? null : {
      for service in keys(local.backend_ports) : service => var.backend_image_tag
    }
  )

  repo_root                    = abspath("${path.root}/../../..")
  frontend_artifact_bucket     = "foraf-date-qa-web-artifacts-${var.aws_account_id}"
  frontend_artifact_reader_arn = "arn:aws:iam::${var.aws_account_id}:role/LabRole"
}

module "network" {
  source = "./modules/network"

  name                 = local.name
  vpc_cidr             = "10.42.0.0/16"
  application_services = toset(concat(keys(local.databases), ["rabbitmq"]))
}

module "database" {
  source = "./modules/database"

  name                           = local.name
  vpc_id                         = module.network.vpc_id
  subnet_ids                     = module.network.database_subnet_ids
  db_instance_class              = var.db_instance_class
  postgres_version               = var.postgres_version
  skip_final_snapshot            = var.skip_final_snapshot
  databases                      = local.databases
  application_security_group_ids = module.network.application_security_group_ids
}

resource "aws_ecr_repository" "backend" {
  for_each = local.backend_ports

  name                 = "${local.name}-${each.key}"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  tags = {
    Name = "${local.name}-${each.key}-ecr"
  }
}

resource "aws_ecr_repository" "rabbitmq" {
  name                 = "${local.name}-rabbitmq"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  tags = {
    Name = "${local.name}-rabbitmq-ecr"
  }
}

data "aws_ecr_image" "rabbitmq" {
  count = local.backend_image_tags == null ? 0 : 1

  repository_name = aws_ecr_repository.rabbitmq.name
  image_tag       = local.rabbitmq_image_tag
}

module "shared" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "./modules/shared"

  name       = local.name
  aws_region = var.aws_region
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.application_subnet_ids

  client_security_group_ids = {
    for service in local.messaging_services : service => module.network.application_security_group_ids[service]
  }

  rabbitmq_security_group_id = module.network.application_security_group_ids["rabbitmq"]
  rabbitmq_private_ip        = cidrhost(module.network.application_subnet_cidrs[0], 10)
  rabbitmq_image             = "${aws_ecr_repository.rabbitmq.repository_url}@${data.aws_ecr_image.rabbitmq[0].image_digest}"
  instance_profile_name      = var.backend_instance_profile_name

  depends_on = [module.network]
}

module "n8n" {
  count  = var.n8n_enabled ? 1 : 0
  source = "./modules/n8n"

  name                            = local.name
  aws_region                      = var.aws_region
  instance_type                   = var.n8n_instance_type
  instance_profile_name           = var.backend_instance_profile_name
  vpc_id                          = module.network.vpc_id
  public_subnet_id                = module.network.public_subnet_ids[0]
  public_subnet_availability_zone = module.network.public_subnet_azs[0]
  private_ip                      = cidrhost(module.network.public_subnet_cidrs[0], 10)
  ms_patients_security_group_id   = module.network.application_security_group_ids["ms-patients"]
  gmail_sender_email              = var.n8n_gmail_sender_email
  gmail_app_password              = var.n8n_gmail_app_password
  welcome_email_provider          = var.n8n_welcome_email_provider
  outlook_credential_id           = var.n8n_outlook_credential_id
  outlook_bootstrap_credential    = var.n8n_outlook_bootstrap_credential
  credentials_version             = var.n8n_credentials_version

  depends_on = [module.network]
}

module "autoscaling" {
  source = "./modules/autoscaling"

  for_each = local.backend_image_tags == null ? {} : local.backend_ports

  name                  = local.name
  aws_region            = var.aws_region
  instance_type         = var.backend_instance_type
  subnet_ids            = module.network.application_subnet_ids
  security_group_id     = module.network.application_security_group_ids[each.key]
  instance_profile_name = var.backend_instance_profile_name
  ebs_kms_key_arn       = aws_kms_key.ebs.arn
  service_name          = each.key
  port                  = each.value

  image_repository_url = aws_ecr_repository.backend[each.key].repository_url
  image_digest         = data.aws_ecr_image.backend[each.key].image_digest

  database_name              = local.databases[each.key]
  database_host              = module.database.databases[each.key].host
  database_port              = 5432
  database_master_secret_arn = module.database.databases[each.key].master_secret_arn

  auth_base_url = each.key == "ms-patients" ? module.ingress[0].internal_auth_base_url : ""

  redis_host          = contains(local.messaging_services, each.key) ? module.shared[0].redis_host : ""
  redis_port          = contains(local.messaging_services, each.key) ? module.shared[0].redis_port : 0
  rabbitmq_host       = contains(local.messaging_services, each.key) ? module.shared[0].rabbitmq_host : ""
  rabbitmq_secret_arn = contains(local.messaging_services, each.key) ? module.shared[0].rabbitmq_secret_arn : ""
  # MedicalProfessionals and ServiceCatalog call each other through the internal load balancer.
  internal_base_url = contains(local.messaging_services, each.key) ? module.ingress[0].internal_auth_base_url : ""

  target_group_arn = module.ingress[0].target_group_arns[each.key]
  # The catalog also answers gRPC, behind its own network load balancer.
  grpc_address          = each.key == "ms-medical-professionals" ? module.ingress[0].grpc_address : ""
  grpc_target_group_arn = each.key == "ms-service-catalog" ? module.ingress[0].grpc_target_group_arn : ""
  alarm_topic_arn       = aws_sns_topic.alerts.arn

  jwt_private_key_secret_arn = var.jwt != null ? var.jwt.private_key_secret_arn : ""
  jwt_public_key_b64         = var.jwt != null ? var.jwt.public_key_b64 : ""
  jwt_issuer                 = var.jwt != null ? var.jwt.issuer : ""
  jwt_audience               = var.jwt != null ? var.jwt.audience : ""
  jwt_key_id                 = var.jwt != null ? var.jwt.key_id : ""

  auth_staff_seed_secret_arn = var.auth_staff_seed_secret_arn

  auth_cors_allowed_origins     = distinct(concat(var.auth_cors_allowed_origins, [regex("^https://[^/]+", module.ingress[0].api_base_url)]))
  patients_cors_allowed_origins = distinct(concat(var.patients_cors_allowed_origins, [regex("^https://[^/]+", module.ingress[0].api_base_url)]))

  webhook_enabled            = var.n8n_enabled && each.key == "ms-patients"
  webhook_url                = var.n8n_enabled ? module.n8n[0].webhook_url : ""
  webhook_runtime_secret_arn = var.n8n_enabled ? module.n8n[0].runtime_secret_arn : ""
  webhook_secret_version     = var.n8n_enabled ? var.n8n_credentials_version : 0

  secret_ids = merge(
    { database = module.database.databases[each.key].master_secret_arn },
    contains(local.messaging_services, each.key) ? { rabbitmq = module.shared[0].rabbitmq_secret_arn } : {},
    each.key == "ms-auth" && var.jwt != null ? { jwt = var.jwt.private_key_secret_arn } : {},
    each.key == "ms-auth" && var.auth_staff_seed_secret_arn != "" ? { staff_seed = var.auth_staff_seed_secret_arn } : {},
    each.key == "ms-patients" && var.n8n_enabled ? { webhook = module.n8n[0].runtime_secret_arn } : {},
  )

  # One self-healing instance per service keeps QA within the lab instance limit.
  min_size                  = 1
  desired_capacity          = 1
  max_size                  = 1
  health_check_grace_period = 300
  health_check_type         = "ELB"

  # ms-auth must not boot before the key policy replaces the initial one, which denies every instance.
  depends_on = [module.database, module.network, module.shared, aws_secretsmanager_secret_policy.jwt_signing_key]
}

# Runs only when a launch template version changes, and replaces only the instances left on an older one.
resource "terraform_data" "replace_outdated_instances" {
  count = length(module.autoscaling) > 0 ? 1 : 0

  triggers_replace = { for service, group in module.autoscaling : service => group.launch_template_latest_version }

  provisioner "local-exec" {
    interpreter = ["bash"]
    command     = "${path.module}/scripts/replace-outdated-instances.sh"
    environment = {
      AWS_REGION = var.aws_region
    }
  }
}

data "aws_ecr_image" "backend" {
  for_each = local.backend_image_tags == null ? {} : local.backend_ports

  repository_name = aws_ecr_repository.backend[each.key].name
  image_tag       = local.backend_image_tags[each.key]
}

resource "aws_vpc_security_group_egress_rule" "patients_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-patients"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-patients-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "medical_professionals_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-medical-professionals"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-medp-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "service_catalog_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-service-catalog"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-srvc-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "patients_to_n8n" {
  count = var.n8n_enabled ? 1 : 0

  security_group_id            = module.network.application_security_group_ids["ms-patients"]
  referenced_security_group_id = module.n8n[0].security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 5678
  to_port                      = 5678

  tags = {
    Name = "${local.name}-patients-to-n8n"
  }
}

# The Secrets Manager endpoint has private DNS, so n8n reaches it through the VPC, not the internet.
resource "aws_vpc_security_group_ingress_rule" "endpoint_from_n8n" {
  count = var.n8n_enabled ? 1 : 0

  security_group_id            = module.network.endpoints_security_group_id
  referenced_security_group_id = module.n8n[0].security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${local.name}-n8n-endpoint-ingress"
  }
}

module "frontend" {
  source = "./modules/clients/frontend"

  site_bucket_name         = var.frontend_bucket_name
  artifact_bucket_name     = local.frontend_artifact_bucket
  artifact_reader_role_arn = local.frontend_artifact_reader_arn
  aws_region               = var.aws_region
  web_base_path            = "/qa/"

  upload_frontend = var.frontend_upload_enabled && local.backend_image_tags != null

  api_base_url          = "/qa/api/auth"
  patients_api_base_url = "/qa/api/patients"

  upload_android_apk       = var.frontend_native_downloads_enabled
  upload_desktop_installer = var.frontend_native_downloads_enabled
  android_apk_path         = "${local.repo_root}/clients/android/app/build/outputs/apk/debug/app-debug.apk"
  desktop_installer_path   = "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-1.0.0-x64.exe"
}
