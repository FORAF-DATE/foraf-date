resource "aws_db_subnet_group" "qa" {
  name       = "${var.name}-db"
  subnet_ids = var.subnet_ids

  tags = {
    Name = "${var.name}-db-subnet-group"
  }
}

resource "aws_security_group" "database" {
  for_each = var.databases

  name        = "${var.name}-${each.key}-db"
  description = "Private PostgreSQL for ${each.key}"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name}-${each.key}-db-sg"
  }
}

resource "aws_db_instance" "database" {
  for_each = var.databases

  identifier                  = "${var.name}-${each.key}"
  engine                      = "postgres"
  engine_version              = var.postgres_version
  instance_class              = var.db_instance_class
  db_name                     = each.value
  username                    = "${each.value}_admin"
  manage_master_user_password = true
  port                        = 5432

  db_subnet_group_name   = aws_db_subnet_group.qa.name
  vpc_security_group_ids = [aws_security_group.database[each.key].id]
  publicly_accessible    = false
  multi_az               = false

  storage_type              = "gp3"
  allocated_storage         = 20
  storage_encrypted         = true
  backup_retention_period   = 7
  copy_tags_to_snapshot     = true
  skip_final_snapshot       = false
  final_snapshot_identifier = "${var.name}-${each.key}-final"

  tags = {
    Name = "${var.name}-${each.key}"
  }
}
