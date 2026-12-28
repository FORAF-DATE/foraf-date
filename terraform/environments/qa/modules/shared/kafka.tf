# The Kafka broker of MS-Appointments: one KRaft node on EC2, because the AWS Academy lab does not allow Amazon
# MSK. Clients connect without TLS or authentication; only their security groups reach the port.

resource "aws_vpc_security_group_ingress_rule" "kafka_from_clients" {
  for_each = var.kafka_client_security_group_ids

  security_group_id            = var.kafka_security_group_id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 9092
  to_port                      = 9092

  tags = {
    Name = "${var.name}-kafka-from-${each.key}"
  }
}

resource "aws_vpc_security_group_egress_rule" "clients_to_kafka" {
  for_each = var.kafka_client_security_group_ids

  security_group_id            = each.value
  referenced_security_group_id = var.kafka_security_group_id
  ip_protocol                  = "tcp"
  from_port                    = 9092
  to_port                      = 9092

  tags = {
    Name = "${var.name}-${each.key}-to-kafka"
  }
}

# A fixed private IP is the address the broker advertises to its clients.
resource "aws_instance" "kafka" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.kafka_instance_type
  subnet_id                   = var.subnet_ids[0]
  private_ip                  = var.kafka_private_ip
  associate_public_ip_address = false
  vpc_security_group_ids      = [var.kafka_security_group_id]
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
      Name = "${var.name}-kafka-root"
    }
  }

  user_data_base64 = base64encode(templatefile("${path.module}/kafka-bootstrap.sh.tftpl", {
    region     = var.aws_region
    image      = var.kafka_image
    registry   = split("/", var.kafka_image)[0]
    private_ip = var.kafka_private_ip
  }))

  tags = {
    Name = "${var.name}-kafka"
  }
}

# Starts the broker again if someone stops it. Terraform reports the drift in the plan.
resource "aws_ec2_instance_state" "kafka" {
  instance_id = aws_instance.kafka.id
  state       = "running"
}
