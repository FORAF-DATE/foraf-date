output "databases" {
  value = {
    for service, database in aws_db_instance.database : service => {
      name              = database.db_name
      host              = database.address
      port              = database.port
      security_group_id = aws_security_group.database[service].id
      master_secret_arn = database.master_user_secret[0].secret_arn
    }
  }
}
