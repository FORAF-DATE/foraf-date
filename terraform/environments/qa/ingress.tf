module "ingress" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "./modules/ingress"

  name                       = local.name
  aws_region                 = var.aws_region
  vpc_id                     = module.network.vpc_id
  private_subnet_ids         = module.network.application_subnet_ids
  backend_security_group_ids = module.network.application_security_group_ids
  qa_microservices = {
    for service, cfg in local.qa_microservices : service => {
      port              = cfg.port
      api_path_prefix   = cfg.api_path_prefix
      api_path_segment  = cfg.api_path_segment
      health_check_path = cfg.health_check_path
      alb_priority      = cfg.alb_priority
    }
  }
  instance_ids = local.backend_image_tags == null ? {} : {
    for service, instance in module.backend[0].instances : service => instance.id
  }

  frontend_artifact_bucket            = module.frontend.artifact_bucket_name
  frontend_artifact_prefix            = module.frontend.artifact_prefix
  api_gateway_s3_integration_role_arn = local.frontend_artifact_reader_arn
}
