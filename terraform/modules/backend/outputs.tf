output "instances" {
  value = {
    for service, instance in aws_instance.backend : service => {
      id         = instance.id
      private_ip = instance.private_ip
    }
  }
}
