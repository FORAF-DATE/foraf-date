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

resource "aws_subnet" "application" {
  count = length(aws_subnet.database)

  vpc_id                  = aws_vpc.qa.id
  availability_zone       = aws_subnet.database[count.index].availability_zone
  cidr_block              = cidrsubnet(aws_vpc.qa.cidr_block, 8, count.index + length(aws_subnet.database))
  map_public_ip_on_launch = false

  tags = {
    Name = "${var.name}-private-app-subnet-${count.index + 1}"
  }
}

resource "aws_route_table" "application" {
  vpc_id = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-private-app-routes"
  }
}

resource "aws_route_table_association" "application" {
  count = length(aws_subnet.application)

  subnet_id      = aws_subnet.application[count.index].id
  route_table_id = aws_route_table.application.id
}

resource "aws_security_group" "application" {
  for_each = var.application_services

  name        = "${var.name}-${each.key}-app"
  description = "Private application traffic for ${each.key}"
  vpc_id      = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-${each.key}-app-sg"
  }
}

resource "aws_internet_gateway" "public" {
  vpc_id = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-igw"
  }
}

resource "aws_subnet" "public" {
  count = 2

  vpc_id                  = aws_vpc.qa.id
  availability_zone       = sort(data.aws_availability_zones.available.names)[count.index]
  cidr_block              = cidrsubnet(aws_vpc.qa.cidr_block, 8, count.index + 4)
  map_public_ip_on_launch = false

  tags = {
    Name = "${var.name}-public-subnet-${count.index + 1}"
  }
}

resource "aws_route_table" "public" {
  vpc_id = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-public-routes"
  }
}

resource "aws_route" "public_default" {
  route_table_id         = aws_route_table.public.id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.public.id
}

resource "aws_route_table_association" "public" {
  count = length(aws_subnet.public)

  subnet_id      = aws_subnet.public[count.index].id
  route_table_id = aws_route_table.public.id
}
