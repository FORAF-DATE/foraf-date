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

output "backend_instances" {
  value = try(module.backend[0].instances, {})
}

output "api_base_url" {
  value = try("http://${module.ingress[0].alb_dns_name}", null)
}

output "backend_target_groups" {
  value = try(module.ingress[0].target_group_arns, {})
}
