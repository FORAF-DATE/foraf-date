output "vpc_id" {
  value = aws_vpc.qa.id
}

output "database_subnet_ids" {
  value      = aws_subnet.database[*].id
  depends_on = [aws_route_table_association.database]
}

output "application_subnet_ids" {
  value      = aws_subnet.application[*].id
  depends_on = [aws_route_table_association.application]
}

output "application_subnet_cidrs" {
  value = aws_subnet.application[*].cidr_block
}

output "public_subnet_ids" {
  value      = aws_subnet.public[*].id
  depends_on = [aws_route_table_association.public]
}

output "public_subnet_cidrs" {
  value = aws_subnet.public[*].cidr_block
}

output "public_subnet_azs" {
  value = aws_subnet.public[*].availability_zone
}

output "application_route_table_id" {
  value = aws_route_table.application.id
}

output "application_security_group_ids" {
  value = {
    for service, group in aws_security_group.application : service => group.id
  }
}

output "endpoints_security_group_id" {
  value = aws_security_group.endpoints.id
}

output "s3_prefix_list_id" {
  value = aws_vpc_endpoint.s3.prefix_list_id
}
