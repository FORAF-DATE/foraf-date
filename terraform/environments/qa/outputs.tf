output "vpc_id" {
  value = module.network.vpc_id
}

output "databases" {
  value = module.database.databases
}
