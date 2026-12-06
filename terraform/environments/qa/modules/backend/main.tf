locals {
  services = toset(keys(var.ports))
}

data "aws_ami" "amazon_linux" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-2023.*-kernel-*-x86_64"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
}

data "aws_ecr_image" "backend" {
  for_each = local.services

  repository_name = var.repositories[each.key].name
  image_tag       = var.image_tags[each.key]
}

resource "aws_instance" "backend" {
  for_each = local.services

  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.instance_type
  subnet_id                   = var.subnet_ids[each.key == "ms-auth" ? 0 : 1]
  private_ip                  = each.key == "ms-auth" ? var.auth_private_ip : null
  associate_public_ip_address = false
  vpc_security_group_ids      = [var.security_groups[each.key]]
  iam_instance_profile        = var.instance_profile_name
  user_data_replace_on_change = true

  lifecycle {
    ignore_changes = [ami]
  }

  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    encrypted   = true
    volume_type = "gp3"

    tags = {
      Name = "${var.name}-${each.key}-root"
    }
  }

  user_data = templatefile("${path.module}/bootstrap.sh.tftpl", {
    region                        = var.aws_region
    service                       = each.key
    image                         = "${var.repositories[each.key].repository_url}@${data.aws_ecr_image.backend[each.key].image_digest}"
    registry                      = split("/", var.repositories[each.key].repository_url)[0]
    port                          = var.ports[each.key]
    database                      = var.databases[each.key]
    auth_base_url                 = "http://${var.auth_private_ip}:${var.ports["ms-auth"]}"
    jwt_private_key_secret_arn    = each.key == "ms-auth" ? var.jwt.private_key_secret_arn : ""
    jwt_access_probe_secret_arn   = each.key == "ms-patients" ? var.jwt.private_key_secret_arn : ""
    jwt_public_key_b64            = var.jwt.public_key_b64
    jwt_issuer                    = var.jwt.issuer
    jwt_audience                  = var.jwt.audience
    jwt_key_id                    = var.jwt.key_id
    auth_staff_seed_secret_arn    = each.key == "ms-auth" ? var.auth_staff_seed_secret_arn : ""
    auth_cors_allowed_origins     = join(",", var.auth_cors_allowed_origins)
    patients_cors_allowed_origins = join(",", var.patients_cors_allowed_origins)
    webhook_enabled               = each.key == "ms-patients" && var.webhook_enabled
    welcome_whatsapp_enabled      = each.key == "ms-patients" && var.welcome_whatsapp_enabled
    webhook_url                   = each.key == "ms-patients" ? var.webhook_url : ""
    webhook_runtime_secret_arn    = each.key == "ms-patients" ? var.webhook_runtime_secret_arn : ""
    webhook_secret_version        = each.key == "ms-patients" ? var.webhook_secret_version : 0
  })

  tags = {
    Name = "${var.name}-${each.key}-ec2"
  }

  depends_on = [
    aws_secretsmanager_secret_policy.jwt_signing_key,
    aws_vpc_endpoint.interface,
    aws_vpc_security_group_ingress_rule.endpoint_from_backend,
    aws_vpc_security_group_ingress_rule.endpoint_from_n8n,
    aws_vpc_security_group_egress_rule.backend_to_endpoint,
    aws_vpc_security_group_egress_rule.backend_to_s3,
    aws_vpc_security_group_ingress_rule.auth_from_patients,
    aws_vpc_security_group_egress_rule.patients_to_auth,
    aws_vpc_security_group_egress_rule.patients_to_n8n,
  ]
}
