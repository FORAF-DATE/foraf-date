# Windows instance that creates the organizational units, groups and staff accounts and then joins
# the domain. The learner lab denies the Directory Service Data API, so it is the only way to
# manage the directory objects. It has no public address and is driven through SSM.
data "aws_ami" "windows" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["Windows_Server-2022-English-Full-Base-*"]
  }
}

data "aws_region" "current" {}

resource "aws_security_group" "admin" {
  name        = "${var.name}-directory-admin"
  description = "Directory administration instance"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-directory-admin-sg"
  }
}

resource "aws_vpc_security_group_egress_rule" "admin_to_vpc" {
  security_group_id = aws_security_group.admin.id
  cidr_ipv4         = var.vpc_cidr
  ip_protocol       = "-1"
  description       = "Directory controllers and VPC endpoints"
}

resource "aws_vpc_security_group_ingress_rule" "endpoints_from_admin" {
  security_group_id            = var.endpoints_security_group_id
  referenced_security_group_id = aws_security_group.admin.id
  ip_protocol                  = "tcp"
  from_port                    = 443
  to_port                      = 443

  tags = {
    Name = "${var.name}-directory-admin-endpoint-ingress"
  }
}

resource "aws_instance" "admin" {
  ami                    = data.aws_ami.windows.id
  instance_type          = var.instance_type
  subnet_id              = var.subnet_ids[0]
  vpc_security_group_ids = [aws_security_group.admin.id]
  iam_instance_profile   = var.instance_profile_name

  associate_public_ip_address = false

  metadata_options {
    http_tokens = "required"
  }

  root_block_device {
    volume_size = 40
    volume_type = "gp3"
    encrypted   = true
  }

  tags = {
    Name = "${var.name}-directory-admin"
  }

  lifecycle {
    ignore_changes = [ami]
  }
}

resource "aws_ssm_document" "seed" {
  name            = "${var.name}-directory-seed"
  document_type   = "Command"
  document_format = "JSON"

  content = jsonencode({
    schemaVersion = "2.2"
    description   = "Create the organizational units, groups and staff accounts of the directory and join the domain"
    parameters = {
      DomainName     = { type = "String", description = "Directory domain name" }
      DnsAddresses   = { type = "String", description = "Comma separated DNS addresses of the controllers" }
      AdminSecretId  = { type = "String", description = "Secret with the directory administrator" }
      StaffSecretId  = { type = "String", description = "Secret with the staff usernames and passwords" }
      StaffAccounts  = { type = "String", description = "JSON list of the staff accounts and the secret keys they use" }
      ReaderSecretId = { type = "String", description = "Secret with the read-only account that MS-Auth uses" }
      Region         = { type = "String", description = "AWS region of the secrets" }
    }
    mainSteps = [{
      action = "aws:runPowerShellScript"
      name   = "seedDirectory"
      inputs = {
        timeoutSeconds = "3000"
        runCommand     = split("\n", file("${path.module}/scripts/seed-directory.ps1"))
      }
    }]
  })
}

resource "aws_ssm_association" "seed" {
  name             = aws_ssm_document.seed.name
  association_name = "${var.name}-directory-seed"

  # The script is repeatable, so it runs again every 30 minutes until the instance is a member of
  # the domain and every account exists.
  schedule_expression = "rate(30 minutes)"

  targets {
    key    = "InstanceIds"
    values = [aws_instance.admin.id]
  }

  parameters = {
    DomainName     = var.domain_name
    DnsAddresses   = join(",", aws_directory_service_directory.this.dns_ip_addresses)
    AdminSecretId  = aws_secretsmanager_secret.admin.arn
    StaffSecretId  = var.staff_seed_secret_arn
    ReaderSecretId = aws_secretsmanager_secret.reader.arn
    StaffAccounts = jsonencode([
      for account in values(var.staff_accounts) : {
        usernameKey = account.username_key
        passwordKey = account.password_key
        group       = account.group
      }
    ])
    Region = data.aws_region.current.region
  }

  depends_on = [aws_secretsmanager_secret_version.admin, aws_secretsmanager_secret_version.reader]
}
