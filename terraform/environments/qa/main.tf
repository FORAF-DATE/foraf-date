locals {
  name = "foraf-date-qa"

  databases = {
    ms-auth     = "ms_auth"
    ms-patients = "ms_patients"

    ms-medical-professionals = "ms_medp"
    ms-service-catalog       = "ms_srvc"
    ms-appointments          = "ms_appt"
    ms-medical-records       = "ms_mrec"
    ms-clinical-orders       = "ms_cord"
  }

  backend_ports = {
    ms-auth     = 8080
    ms-patients = 8081

    ms-medical-professionals = 8082
    ms-service-catalog       = 8083
    ms-appointments          = 8084
    ms-payments              = 8085
    ms-medical-records       = 8086
    ms-clinical-orders       = 8087
  }

  # Services that use the shared Redis node and RabbitMQ broker.
  messaging_services = toset(["ms-medical-professionals", "ms-service-catalog", "ms-appointments", "ms-payments", "ms-medical-records", "ms-clinical-orders"])

  rabbitmq_image_tag = "3.13-management-alpine"

  # MS-MedicalProfessionals publishes schedule changes to Kafka and MS-Appointments reads them.
  kafka_clients   = toset(["ms-medical-professionals", "ms-appointments", "ms-payments", "ms-clinical-orders"])
  kafka_image_tag = "3.9.1"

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
  application_services = toset(concat(keys(local.databases), ["ms-payments", "rabbitmq", "kafka"]))

  # The directory administration instance reaches SSM through these endpoints.
  extra_interface_endpoints = var.enable_directory ? ["ssm", "ssmmessages", "ec2messages"] : []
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

resource "aws_ecr_repository" "kafka" {
  name                 = "${local.name}-kafka"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  tags = {
    Name = "${local.name}-kafka-ecr"
  }
}

data "aws_ecr_image" "kafka" {
  count = local.backend_image_tags == null ? 0 : 1

  repository_name = aws_ecr_repository.kafka.name
  image_tag       = local.kafka_image_tag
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

  kafka_client_security_group_ids = {
    for service in local.kafka_clients : service => module.network.application_security_group_ids[service]
  }
  kafka_security_group_id = module.network.application_security_group_ids["kafka"]
  kafka_private_ip        = cidrhost(module.network.application_subnet_cidrs[0], 11)
  kafka_image             = "${aws_ecr_repository.kafka.repository_url}@${data.aws_ecr_image.kafka[0].image_digest}"

  depends_on = [module.network]
}

module "n8n" {
  count  = var.n8n_enabled ? 1 : 0
  source = "./modules/n8n"

  name                          = local.name
  aws_region                    = var.aws_region
  instance_type                 = var.n8n_instance_type
  instance_profile_name         = var.backend_instance_profile_name
  vpc_id                        = module.network.vpc_id
  subnet_id                     = module.network.application_subnet_ids[0]
  subnet_availability_zone      = module.network.application_subnet_azs[0]
  private_ip                    = cidrhost(module.network.application_subnet_cidrs[0], 12)
  ms_patients_security_group_id = module.network.application_security_group_ids["ms-patients"]
  gmail_sender_email            = var.n8n_gmail_sender_email
  gmail_app_password            = var.n8n_gmail_app_password
  outlook_sender_email          = var.n8n_hotmail_outlook_sender_email
  outlook_bootstrap_credential  = var.n8n_outlook_bootstrap_credential
  credentials_version           = var.n8n_credentials_version

  depends_on = [module.network]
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

resource "aws_vpc_security_group_egress_rule" "appointments_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-appointments"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-appt-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "payments_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-payments"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-pay-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "medical_records_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-medical-records"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-mrec-to-internal-alb"
  }
}

resource "aws_vpc_security_group_egress_rule" "clinical_orders_to_internal_alb" {
  count = local.backend_image_tags == null ? 0 : 1

  security_group_id            = module.network.application_security_group_ids["ms-clinical-orders"]
  referenced_security_group_id = module.ingress[0].alb_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 80
  to_port                      = 80

  tags = {
    Name = "${local.name}-cord-to-internal-alb"
  }
}

# Stripe, and the AWS APIs without a private endpoint, through the NAT gateway.
resource "aws_vpc_security_group_egress_rule" "payments_https" {
  security_group_id = module.network.application_security_group_ids["ms-payments"]
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443

  tags = {
    Name = "${local.name}-pay-https"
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

  catalog_api_base_url      = "/qa/api/v1"
  appointments_api_base_url = "/qa/api/v1/appointments"
  payments_api_base_url     = "/qa/api/v1/payments"
  records_api_base_url      = "/qa/api/v1/records"
  orders_api_base_url       = "/qa/api/v1/orders"
  stripe_publishable_key    = var.pay_stripe_publishable_key

  upload_android_apk       = var.frontend_native_downloads_enabled
  upload_desktop_installer = var.frontend_native_downloads_enabled
  android_apk_path         = "${local.repo_root}/clients/android/app/build/outputs/apk/debug/app-debug.apk"
  desktop_installer_path   = "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-1.0.0-x64.exe"
}

module "directory" {
  count  = var.enable_directory ? 1 : 0
  source = "./modules/directory"

  name       = local.name
  vpc_id     = module.network.vpc_id
  subnet_ids = module.network.application_subnet_ids

  ldap_client_security_group_ids = {
    ms-auth = module.network.application_security_group_ids["ms-auth"]
  }

  staff_seed_secret_arn       = var.auth_staff_seed_secret_arn
  vpc_cidr                    = module.network.vpc_cidr
  endpoints_security_group_id = module.network.endpoints_security_group_id
  instance_profile_name       = var.backend_instance_profile_name
}

# Ends the sessions of staff whose account the directory disables or deletes, or whose role group it removes them
# from. Without Fargate there is no MS-Auth to tell.
module "directory_events" {
  count  = var.enable_directory && local.fargate_enabled ? 1 : 0
  source = "./modules/directory-events"

  name                        = local.name
  directory_id                = module.directory[0].id
  vpc_id                      = module.network.vpc_id
  subnet_ids                  = module.network.application_subnet_ids
  alb_security_group_id       = module.ingress[0].alb_security_group_id
  endpoints_security_group_id = module.network.endpoints_security_group_id
  notice_url                  = module.ingress[0].internal_notices_url
  notice_port                 = module.ingress[0].internal_notices_port
  role_arn                    = local.frontend_artifact_reader_arn
  alarm_topic_arn             = aws_sns_topic.alerts.arn
}
