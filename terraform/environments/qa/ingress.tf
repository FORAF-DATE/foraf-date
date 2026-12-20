module "ingress" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "./modules/ingress"

  name                        = local.name
  aws_region                  = var.aws_region
  vpc_id                      = module.network.vpc_id
  private_subnet_ids          = module.network.application_subnet_ids
  backend_security_group_ids  = module.network.application_security_group_ids
  ports                       = local.backend_ports
  instance_profile_name       = var.backend_instance_profile_name
  s3_prefix_list_id           = module.network.s3_prefix_list_id
  endpoints_security_group_id = module.network.endpoints_security_group_id
  frontend_enabled            = var.frontend_upload_enabled
  frontend_artifact_bucket    = module.frontend.artifact_bucket_name
  frontend_artifact_prefix    = module.frontend.artifact_prefix
  health_check_path           = "/actuator/health"

  throttling_rate_limit        = var.throttling_rate_limit
  throttling_burst_limit       = var.throttling_burst_limit
  login_throttling_rate_limit  = var.login_throttling_rate_limit
  login_throttling_burst_limit = var.login_throttling_burst_limit
}
