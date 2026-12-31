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

resource "aws_security_group" "bastion" {
  name        = "${var.name}-bastion"
  description = "Only administrative entry to the private QA resources"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-bastion-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "ssh" {
  for_each = var.allowed_cidrs

  security_group_id = aws_security_group.bastion.id
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 22
  to_port           = 22

  tags = {
    Name = "${var.name}-bastion-ssh"
  }
}

resource "aws_vpc_security_group_egress_rule" "to_target" {
  for_each = var.targets

  security_group_id            = aws_security_group.bastion.id
  referenced_security_group_id = each.value.security_group_id
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port

  tags = {
    Name = "${var.name}-bastion-to-${each.key}"
  }
}

resource "aws_vpc_security_group_ingress_rule" "from_bastion" {
  for_each = var.targets

  security_group_id            = each.value.security_group_id
  referenced_security_group_id = aws_security_group.bastion.id
  ip_protocol                  = "tcp"
  from_port                    = each.value.port
  to_port                      = each.value.port

  tags = {
    Name = "${var.name}-${each.key}-from-bastion"
  }
}

resource "aws_key_pair" "administrator" {
  key_name   = "${var.name}-bastion"
  public_key = var.public_key
}

resource "aws_instance" "bastion" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.instance_type
  subnet_id                   = var.subnet_id
  vpc_security_group_ids      = [aws_security_group.bastion.id]
  key_name                    = aws_key_pair.administrator.key_name
  user_data_replace_on_change = true

  lifecycle {
    ignore_changes = [ami]
  }

  metadata_options {
    http_tokens = "required"
  }

  root_block_device {
    encrypted   = true
    volume_type = "gp3"
  }

  # Keys only, no root, idle shells and dead connections closed and every login logged. The file name sorts first because sshd keeps
  # the first value it reads.
  user_data = <<-SCRIPT
    #!/bin/bash
    set -euo pipefail
    cat > /etc/ssh/sshd_config.d/00-foraf-hardening.conf <<'CONF'
    PasswordAuthentication no
    KbdInteractiveAuthentication no
    PermitRootLogin no
    X11Forwarding no
    ClientAliveInterval 300
    ClientAliveCountMax 2
    LogLevel VERBOSE
    CONF
    echo 'readonly TMOUT=600; export TMOUT' > /etc/profile.d/idle-timeout.sh
    sshd -t
    systemctl restart sshd
  SCRIPT

  tags = {
    Name = "${var.name}-bastion-ec2"
  }
}

resource "aws_eip" "bastion" {
  domain   = "vpc"
  instance = aws_instance.bastion.id

  tags = {
    Name = "${var.name}-bastion-ip"
  }
}
