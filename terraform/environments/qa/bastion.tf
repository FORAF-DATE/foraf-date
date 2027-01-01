# The bastion exists only when an administrator address and key are configured.
locals {
  bastion_enabled = length(var.bastion_allowed_cidrs) > 0 && var.bastion_public_key != ""

  # A new database is not in the state when "terraform console" runs, before the apply (see fargate.tf).
  bastion_database_targets = {
    for service in keys(local.databases) : "${service}-db" => {
      security_group_id = try(module.database.security_group_ids[service], "")
      port              = 5432
    }
  }

  # n8n, RabbitMQ and Kafka run on EC2 and take SSH and tunnels to their ports; Redis and the internal load balancer
  # take tunnels. The Fargate tasks have no SSH.
  bastion_n8n_targets = var.n8n_enabled ? {
    n8n-ssh = { security_group_id = module.n8n[0].security_group_id, port = 22 }
    n8n-web = { security_group_id = module.n8n[0].security_group_id, port = 5678 }
  } : {}

  bastion_shared_targets = local.backend_image_tags == null ? {} : {
    rabbitmq-ssh = { security_group_id = module.network.application_security_group_ids["rabbitmq"], port = 22 }
    kafka-ssh    = { security_group_id = module.network.application_security_group_ids["kafka"], port = 22 }
    redis        = { security_group_id = module.shared[0].redis_security_group_id, port = 6379 }
    rabbitmq-web = { security_group_id = module.network.application_security_group_ids["rabbitmq"], port = 15672 }
    kafka        = { security_group_id = module.network.application_security_group_ids["kafka"], port = 9092 }
    internal-alb = { security_group_id = module.ingress[0].alb_security_group_id, port = 80 }
  }

  bastion_directory_targets = var.enable_directory ? {
    ldap = { security_group_id = module.directory[0].security_group_id, port = 389 }
  } : {}
}

module "bastion" {
  count  = local.bastion_enabled ? 1 : 0
  source = "./modules/bastion"

  name          = local.name
  vpc_id        = module.network.vpc_id
  subnet_id     = module.network.public_subnet_ids[0]
  allowed_cidrs = var.bastion_allowed_cidrs
  public_key    = var.bastion_public_key
  targets = merge(local.bastion_database_targets, local.bastion_n8n_targets, local.bastion_shared_targets,
  local.bastion_directory_targets)
}
