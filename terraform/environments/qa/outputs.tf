output "vpc_id" {
  value = module.network.vpc_id
}

output "databases" {
  value = module.database.databases
}

output "application_subnet_ids" {
  value = module.network.application_subnet_ids
}

output "application_security_group_ids" {
  value = module.network.application_security_group_ids
}

output "backend_repository_urls" {
  value = { for service, repository in aws_ecr_repository.backend : service => repository.repository_url }
}

output "autoscaling_groups" {
  value = {
    for service, asg in module.autoscaling : service => {
      name = asg.autoscaling_group_name
      arn  = asg.autoscaling_group_arn
    }
  }
}

output "launch_templates" {
  value = {
    for service, asg in module.autoscaling : service => {
      id   = asg.launch_template_id
      name = asg.launch_template_name
    }
  }
}

output "n8n_instance" {
  value = try({
    id         = module.n8n[0].instance_id
    private_ip = module.n8n[0].private_ip
  }, {})
}

output "n8n_webhook_url" {
  value = try(module.n8n[0].webhook_url, null)
}

output "api_base_url" {
  value = try(module.ingress[0].api_base_url, null)
}

output "backend_target_groups" {
  value = try(module.ingress[0].target_group_arns, {})
}

output "frontend_target_group_arn" {
  value = try(module.ingress[0].frontend_target_group_arn, null)
}

output "frontend_site_url" {
  value = try(module.ingress[0].api_base_url, null)
}

output "frontend_android_download_url" {
  value = module.frontend.android_download_url
}

output "frontend_desktop_download_url" {
  value = module.frontend.desktop_download_url
}

output "frontend_publish_active" {
  value = var.frontend_upload_enabled && local.backend_image_tags != null
}
