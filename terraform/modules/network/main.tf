data "aws_availability_zones" "available" {
  state = "available"

  filter {
    name   = "zone-type"
    values = ["availability-zone"]
  }
}

resource "aws_vpc" "qa" {
  cidr_block           = var.vpc_cidr
  enable_dns_support   = true
  enable_dns_hostnames = true

  tags = {
    Name = var.name
  }
}

resource "aws_subnet" "database" {
  count = 2

  vpc_id                  = aws_vpc.qa.id
  availability_zone       = sort(data.aws_availability_zones.available.names)[count.index]
  cidr_block              = cidrsubnet(aws_vpc.qa.cidr_block, 8, count.index)
  map_public_ip_on_launch = false

  tags = {
    Name = "${var.name}-private-db-subnet-${count.index + 1}"
  }
}

resource "aws_route_table" "database" {
  vpc_id = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-private-db-routes"
  }
}

resource "aws_route_table_association" "database" {
  count = length(aws_subnet.database)

  subnet_id      = aws_subnet.database[count.index].id
  route_table_id = aws_route_table.database.id
}
