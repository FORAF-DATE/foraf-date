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

resource "aws_ebs_volume" "n8n_data" {
  availability_zone = var.public_subnet_availability_zone
  encrypted         = true
  type              = "gp3"
  size              = 8

  tags = {
    Name = "${var.name}-n8n-data"
  }
}

resource "aws_volume_attachment" "n8n_data" {
  device_name = "/dev/sdf"
  volume_id   = aws_ebs_volume.n8n_data.id
  instance_id = aws_instance.n8n.id
  # EC2 detaches the data volume when the old instance terminates.
  skip_destroy = true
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
    # A stopped instance has no public IP, so Terraform would read false and replace the instance
    # instead of starting it. The setting never changes after creation.
    ignore_changes = [ami, associate_public_ip_address]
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

  user_data_base64 = base64gzip(templatefile("${path.module}/bootstrap.sh.tftpl", {
    name                   = var.name
    region                 = var.aws_region
    private_ip             = var.private_ip
    runtime_secret_arn     = aws_secretsmanager_secret.runtime.arn
    credentials_version    = var.credentials_version
    data_volume_serial     = replace(aws_ebs_volume.n8n_data.id, "-", "")
    welcome_email_provider = var.welcome_email_provider
    outlook_credential_id  = var.welcome_email_provider == "outlook" ? var.outlook_credential_id : ""
    microsoft_ipv4_base64  = filebase64("${path.root}/../../../integrations/n8n/microsoft-ipv4.cjs")
    entrypoint_base64      = filebase64("${path.root}/../../../integrations/n8n/docker-entrypoint.sh")
    workflow_base64        = filebase64("${path.root}/../../../integrations/n8n/patient-welcome-email-workflow.json")
  }))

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

# Starts n8n again if someone stops it. Terraform reports the drift in the plan.
resource "aws_ec2_instance_state" "n8n" {
  instance_id = aws_instance.n8n.id
  state       = "running"
}
