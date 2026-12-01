locals {
  backend_ports = {
    ms-auth     = 8080
    ms-patients = 8081
  }

  backend_image_tags = var.backend_image_tags != null ? var.backend_image_tags : (
    var.backend_image_tag == null ? null : {
      for service in keys(local.backend_ports) : service => var.backend_image_tag
    }
  )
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

module "backend" {
  count  = local.backend_image_tags == null ? 0 : 1
  source = "../../modules/backend"

  name            = local.name
  aws_region      = var.aws_region
  instance_type   = var.backend_instance_type
  image_tags      = local.backend_image_tags
  vpc_id          = module.network.vpc_id
  subnet_ids      = module.network.application_subnet_ids
  route_table_id  = module.network.application_route_table_id
  auth_private_ip = cidrhost(module.network.application_subnet_cidrs[0], 10)
  security_groups = module.network.application_security_group_ids
  databases       = module.database.databases
  ports           = local.backend_ports
  repositories    = aws_ecr_repository.backend
}
