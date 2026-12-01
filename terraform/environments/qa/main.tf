locals {
  name = "foraf-date-qa"
}

module "network" {
  source = "../../modules/network"

  name     = local.name
  vpc_cidr = "10.42.0.0/16"
}

module "database" {
  source = "../../modules/database"

  name              = local.name
  vpc_id            = module.network.vpc_id
  subnet_ids        = module.network.database_subnet_ids
  db_instance_class = var.db_instance_class
  postgres_version  = var.postgres_version

  databases = {
    ms-auth     = "ms_auth"
    ms-patients = "ms_patients"
  }
}
