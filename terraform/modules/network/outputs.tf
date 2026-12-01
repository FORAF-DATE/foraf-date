output "vpc_id" {
  value = aws_vpc.qa.id
}

output "database_subnet_ids" {
  value      = aws_subnet.database[*].id
  depends_on = [aws_route_table_association.database]
}
