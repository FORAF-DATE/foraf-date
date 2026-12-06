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

resource "aws_instance" "n8n" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.instance_type
  subnet_id                   = var.public_subnet_id
  private_ip                  = var.private_ip
  associate_public_ip_address = true
  vpc_security_group_ids      = [aws_security_group.n8n.id]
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
    encrypted             = true
    volume_type           = "gp3"
    volume_size           = 20
    delete_on_termination = true

    tags = {
      Name = "${var.name}-n8n-root"
    }
  }

  user_data = templatefile("${path.module}/bootstrap.sh.tftpl", {
    name                       = var.name
    region                     = var.aws_region
    private_ip                 = var.private_ip
    runtime_secret_arn         = aws_secretsmanager_secret.runtime.arn
    credentials_version        = var.credentials_version
    welcome_whatsapp_enabled   = var.welcome_whatsapp_enabled
    whatsapp_phone_number_id   = var.whatsapp_phone_number_id
    whatsapp_graph_api_version = var.whatsapp_graph_api_version
    whatsapp_template_name     = var.whatsapp_template_name
    whatsapp_template_language = var.whatsapp_template_language
    whatsapp_test_recipient    = var.whatsapp_test_recipient
    entrypoint_base64          = filebase64("${path.root}/../../../integrations/n8n/docker-entrypoint.sh")
    workflow_base64            = filebase64("${path.root}/../../../integrations/n8n/patient-welcome-email-workflow.json")
  })

  tags = {
    Name = "${var.name}-n8n-ec2"
  }

  depends_on = [
    aws_secretsmanager_secret_version.runtime,
    aws_vpc_security_group_egress_rule.n8n_https,
    aws_vpc_security_group_egress_rule.n8n_gmail_smtp,
    aws_vpc_security_group_ingress_rule.webhook_from_patients,
  ]
}
