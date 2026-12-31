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

output "api_base_url" {
  value = try(module.ingress[0].api_base_url, null)
}

output "ecs_cluster_name" {
  value = try(aws_ecs_cluster.backend[0].name, null)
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

output "internal_alb_url" {
  value = try(module.ingress[0].internal_auth_base_url, null)
}

output "bastion_public_ip" {
  value = try(module.bastion[0].public_ip, null)
}
