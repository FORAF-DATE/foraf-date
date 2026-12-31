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

# The private subnets reach the internet only through this gateway, which accepts no connection from outside:
# MS-Payments calls Stripe and n8n sends the e-mails.
resource "aws_eip" "nat" {
  domain = "vpc"

  tags = {
    Name = "${var.name}-nat-ip"
  }
}

resource "aws_nat_gateway" "public" {
  allocation_id = aws_eip.nat.id
  subnet_id     = aws_subnet.public[0].id

  tags = {
    Name = "${var.name}-nat"
  }

  depends_on = [aws_internet_gateway.public]
}

resource "aws_route" "application_default" {
  route_table_id         = aws_route_table.application.id
  destination_cidr_block = "0.0.0.0/0"
  nat_gateway_id         = aws_nat_gateway.public.id
}

data "aws_region" "current" {}

# Free, and keeps the calls of MS-Payments to its tables off the NAT gateway.
resource "aws_vpc_endpoint" "dynamodb" {
  vpc_id            = aws_vpc.qa.id
  service_name      = "com.amazonaws.${data.aws_region.current.region}.dynamodb"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [aws_route_table.application.id]

  tags = {
    Name = "${var.name}-dynamodb-endpoint"
  }
}

resource "aws_security_group" "endpoints" {
  name        = "${var.name}-vpce"
  description = "Private AWS API endpoints used by the QA services"
  vpc_id      = aws_vpc.qa.id

  tags = {
    Name = "${var.name}-vpce-sg"
  }
}

resource "aws_vpc_endpoint" "interface" {
  for_each = setunion(["ecr.api", "ecr.dkr", "secretsmanager", "logs"], var.extra_interface_endpoints)

  vpc_id              = aws_vpc.qa.id
  service_name        = "com.amazonaws.${data.aws_region.current.region}.${each.key}"
  vpc_endpoint_type   = "Interface"
  subnet_ids          = aws_subnet.application[*].id
  security_group_ids  = [aws_security_group.endpoints.id]
  private_dns_enabled = true

  tags = {
    Name = "${var.name}-${replace(each.key, ".", "-")}-endpoint"
  }
}

resource "aws_vpc_endpoint" "s3" {
  vpc_id            = aws_vpc.qa.id
  service_name      = "com.amazonaws.${data.aws_region.current.region}.s3"
  vpc_endpoint_type = "Gateway"
  route_table_ids   = [aws_route_table.application.id]

  tags = {
    Name = "${var.name}-s3-endpoint"
  }
}

resource "aws_vpc_security_group_ingress_rule" "endpoint_from_application" {
  for_each = aws_security_group.application

  security_group_id            = aws_security_group.endpoints.id
  referenced_security_group_id = each.value.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-${each.key}-endpoint-ingress"
  }
}

resource "aws_vpc_security_group_egress_rule" "application_to_endpoint" {
  for_each = aws_security_group.application

  security_group_id            = each.value.id
  referenced_security_group_id = aws_security_group.endpoints.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-${each.key}-endpoint-egress"
  }
}

resource "aws_vpc_security_group_egress_rule" "application_to_s3" {
  for_each = aws_security_group.application

  security_group_id = each.value.id
  prefix_list_id    = aws_vpc_endpoint.s3.prefix_list_id
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443

  tags = {
    Name = "${var.name}-${each.key}-s3-egress"
  }
}
