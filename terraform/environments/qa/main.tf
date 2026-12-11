locals {
  name = "foraf-date-qa"

  databases = {
    ms-auth     = "ms_auth"
    ms-patients = "ms_patients"
  }

  backend_ports = {
    ms-auth     = 8080
    ms-patients = 8081
  }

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
  application_services = toset(keys(local.databases))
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
  vpc_id                = module.network.vpc_id
  subnet_ids            = module.network.application_subnet_ids
  security_group_id     = module.network.application_security_group_ids[each.key]
  instance_profile_name = var.backend_instance_profile_name
  service_name          = each.key
  port                  = each.value

  image_repository_url = aws_ecr_repository.backend[each.key].repository_url
  image_tag            = local.backend_image_tags[each.key]
  image_digest         = data.aws_ecr_image.backend[each.key].image_digest

  database_name              = local.databases[each.key]
  database_host              = module.database.databases[each.key].host
  database_port              = 5432
  database_master_secret_arn = module.database.databases[each.key].master_secret_arn

  auth_private_ip = cidrhost(module.network.application_subnet_cidrs[0], 10)
  auth_port       = local.backend_ports["ms-auth"]

  target_group_arn = module.ingress[0].target_group_arns[each.key]

  jwt_private_key_secret_arn  = var.jwt != null ? var.jwt.private_key_secret_arn : ""
  jwt_access_probe_secret_arn = var.jwt != null ? var.jwt.private_key_secret_arn : ""
  jwt_public_key_b64          = var.jwt != null ? var.jwt.public_key_b64 : ""
  jwt_issuer                  = var.jwt != null ? var.jwt.issuer : ""
  jwt_audience                = var.jwt != null ? var.jwt.audience : ""
  jwt_key_id                  = var.jwt != null ? var.jwt.key_id : ""

  auth_staff_seed_secret_arn = var.auth_staff_seed_secret_arn

  auth_cors_allowed_origins     = var.auth_cors_allowed_origins
  patients_cors_allowed_origins = var.patients_cors_allowed_origins

  webhook_enabled            = var.n8n_enabled && each.key == "ms-patients"
  webhook_url                = var.n8n_enabled ? module.n8n[0].webhook_url : ""
  webhook_runtime_secret_arn = var.n8n_enabled ? module.n8n[0].runtime_secret_arn : ""
  webhook_secret_version     = var.n8n_enabled ? var.n8n_credentials_version : 0

  min_size                  = 2
  desired_capacity          = 2
  max_size                  = 4
  health_check_grace_period = 300
  health_check_type         = "ELB"

  depends_on = [module.database, module.network]
}

data "aws_ecr_image" "backend" {
  for_each = local.backend_ports

  repository_name = aws_ecr_repository.backend[each.key].name
  image_tag       = local.backend_image_tags[each.key]
}

resource "aws_vpc_security_group_ingress_rule" "auth_from_patients" {
  security_group_id            = module.network.application_security_group_ids["ms-auth"]
  referenced_security_group_id = module.network.application_security_group_ids["ms-patients"]
  ip_protocol                  = "tcp"
  from_port                    = local.backend_ports["ms-auth"]
  to_port                      = local.backend_ports["ms-auth"]

  tags = {
    Name = "${local.name}-auth-from-patients"
  }
}

resource "aws_vpc_security_group_egress_rule" "patients_to_auth" {
  security_group_id            = module.network.application_security_group_ids["ms-patients"]
  referenced_security_group_id = module.network.application_security_group_ids["ms-auth"]
  ip_protocol                  = "tcp"
  from_port                    = local.backend_ports["ms-auth"]
  to_port                      = local.backend_ports["ms-auth"]

  tags = {
    Name = "${local.name}-patients-to-auth"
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
  desktop_installer_path   = "${local.repo_root}/clients/desktop/release/FORAF-DATE-Desktop-Setup-0.1.0-x64.exe"
}
