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

  name                          = local.name
  aws_region                    = var.aws_region
  instance_type                 = var.n8n_instance_type
  instance_profile_name         = var.backend_instance_profile_name
  vpc_id                        = module.network.vpc_id
  public_subnet_id              = module.network.public_subnet_ids[0]
  private_ip                    = cidrhost(module.network.public_subnet_cidrs[0], 10)
  ms_patients_security_group_id = module.network.application_security_group_ids["ms-patients"]
  gmail_sender_email            = var.n8n_gmail_sender_email
  gmail_app_password            = var.n8n_gmail_app_password
  welcome_whatsapp_enabled      = var.welcome_whatsapp_enabled
  whatsapp_access_token         = var.whatsapp_access_token
  whatsapp_phone_number_id      = var.whatsapp_phone_number_id
  whatsapp_graph_api_version    = var.whatsapp_graph_api_version
  whatsapp_template_name        = var.whatsapp_template_name
  whatsapp_template_language    = var.whatsapp_template_language
  whatsapp_test_recipient       = var.whatsapp_test_recipient
  credentials_version           = var.n8n_credentials_version

  depends_on = [module.network]
}

module "backend" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "./modules/backend"

  name                          = local.name
  aws_region                    = var.aws_region
  instance_type                 = var.backend_instance_type
  image_tags                    = local.backend_image_tags
  vpc_id                        = module.network.vpc_id
  subnet_ids                    = module.network.application_subnet_ids
  route_table_id                = module.network.application_route_table_id
  auth_private_ip               = cidrhost(module.network.application_subnet_cidrs[0], 10)
  security_groups               = module.network.application_security_group_ids
  databases                     = module.database.databases
  ports                         = local.backend_ports
  repositories                  = aws_ecr_repository.backend
  auth_cors_allowed_origins     = distinct(concat(var.auth_cors_allowed_origins, [module.ingress[0].api_origin]))
  auth_staff_seed_secret_arn    = var.auth_staff_seed_secret_arn
  patients_cors_allowed_origins = distinct(concat(var.patients_cors_allowed_origins, [module.ingress[0].api_origin]))
  instance_profile_name         = var.backend_instance_profile_name
  jwt                           = var.jwt
  webhook_enabled               = var.n8n_enabled
  welcome_whatsapp_enabled      = var.welcome_whatsapp_enabled
  webhook_url                   = var.n8n_enabled ? module.n8n[0].webhook_url : ""
  webhook_runtime_secret_arn    = var.n8n_enabled ? module.n8n[0].runtime_secret_arn : ""
  webhook_secret_version        = var.n8n_enabled ? var.n8n_credentials_version : 0
  n8n_security_group_id         = var.n8n_enabled ? module.n8n[0].security_group_id : null
}

module "ingress" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "./modules/ingress"

  name                       = local.name
  aws_region                 = var.aws_region
  vpc_id                     = module.network.vpc_id
  private_subnet_ids         = module.network.application_subnet_ids
  backend_security_group_ids = module.network.application_security_group_ids
  ports                      = local.backend_ports
  instance_profile_name      = var.backend_instance_profile_name
  s3_prefix_list_id          = local.backend_image_tags == null ? "" : module.backend[0].s3_prefix_list_id
  frontend_enabled           = var.frontend_upload_enabled
  frontend_artifact_bucket   = module.frontend.artifact_bucket_name
  frontend_artifact_prefix   = module.frontend.artifact_prefix
  instance_ids = local.backend_image_tags == null ? {} : {
    for service, instance in module.backend[0].instances : service => instance.id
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
