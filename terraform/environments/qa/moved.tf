moved {
  from = aws_vpc.qa
  to   = module.network.aws_vpc.qa
}

moved {
  from = aws_subnet.database
  to   = module.network.aws_subnet.database
}

moved {
  from = aws_route_table.database
  to   = module.network.aws_route_table.database
}

moved {
  from = aws_route_table_association.database
  to   = module.network.aws_route_table_association.database
}

moved {
  from = aws_db_subnet_group.qa
  to   = module.database.aws_db_subnet_group.qa
}

moved {
  from = aws_security_group.database
  to   = module.database.aws_security_group.database
}

moved {
  from = aws_db_instance.database
  to   = module.database.aws_db_instance.database
}

moved {
  from = aws_vpc_security_group_egress_rule.patients_to_internal_alb
  to   = aws_vpc_security_group_egress_rule.patients_to_internal_alb[0]
}

moved {
  from = aws_vpc_security_group_egress_rule.medical_professionals_to_internal_alb
  to   = aws_vpc_security_group_egress_rule.medical_professionals_to_internal_alb[0]
}

moved {
  from = aws_vpc_security_group_egress_rule.service_catalog_to_internal_alb
  to   = aws_vpc_security_group_egress_rule.service_catalog_to_internal_alb[0]
}
