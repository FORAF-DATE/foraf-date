# The administrator password is only needed when the directory is created, so later plans ignore
# the value this data source returns again. The provider keeps the argument in the Terraform state
# (the state bucket is private and encrypted); the same value is stored in Secrets Manager for the
# administration instance.
data "aws_secretsmanager_random_password" "admin" {
  password_length            = 32
  exclude_characters         = "\"'`\\$@/:;%&|<>(){}[],. "
  require_each_included_type = true
}

resource "aws_directory_service_directory" "this" {
  name       = var.domain_name
  short_name = var.short_name
  password   = data.aws_secretsmanager_random_password.admin.random_password
  type       = "MicrosoftAD"
  edition    = "Standard"

  vpc_settings {
    vpc_id     = var.vpc_id
    subnet_ids = var.subnet_ids
  }

  tags = {
    Name = "${var.name}-directory"
  }

  lifecycle {
    ignore_changes = [password]
  }
}

resource "aws_secretsmanager_secret" "admin" {
  name                    = "${var.name}/directory/admin"
  description             = "Administrator of the ${var.domain_name} directory"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-directory-admin"
  }
}

resource "aws_secretsmanager_secret_version" "admin" {
  secret_id = aws_secretsmanager_secret.admin.id
  secret_string_wo = jsonencode({
    username  = "Admin"
    password  = data.aws_secretsmanager_random_password.admin.random_password
    domain    = var.domain_name
    directory = aws_directory_service_directory.this.id
  })
  secret_string_wo_version = 1
}

# AWS creates and owns the controllers security group. Its inbound rules only admit the VPC
# range and the domain controllers have no public address, so they cannot be reached from the
# Internet. These rules open LDAP from the application services that sign staff in.
resource "aws_vpc_security_group_egress_rule" "ldap_tcp" {
  for_each = var.ldap_client_security_group_ids

  security_group_id            = each.value
  referenced_security_group_id = aws_directory_service_directory.this.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 389
  to_port                      = 389
  description                  = "LDAP to the staff directory"
}

resource "aws_vpc_security_group_egress_rule" "ldap_udp" {
  for_each = var.ldap_client_security_group_ids

  security_group_id            = each.value
  referenced_security_group_id = aws_directory_service_directory.this.security_group_id
  ip_protocol                  = "udp"
  from_port                    = 389
  to_port                      = 389
  description                  = "LDAP to the staff directory"
}

# Read-only account that MS-Auth uses to check, without a person signing in, whether a staff account is still
# enabled. It belongs to no group. The seed script creates it from this secret.
data "aws_secretsmanager_random_password" "reader" {
  password_length            = 32
  exclude_characters         = "\"'`\\$@/:;%&|<>(){}[],. "
  require_each_included_type = true
}

resource "aws_secretsmanager_secret" "reader" {
  name                    = "${var.name}/directory/reader"
  description             = "Read-only account of the ${var.domain_name} directory for MS-Auth"
  recovery_window_in_days = 0

  tags = {
    Name = "${var.name}-directory-reader"
  }
}

resource "aws_secretsmanager_secret_version" "reader" {
  secret_id = aws_secretsmanager_secret.reader.id
  secret_string_wo = jsonencode({
    username = "svc.msauth"
    password = data.aws_secretsmanager_random_password.reader.random_password
  })
  secret_string_wo_version = 1
}
