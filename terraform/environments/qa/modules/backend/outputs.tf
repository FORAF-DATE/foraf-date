output "instances" {
  value = {
    for service, instance in aws_instance.backend : service => {
      id         = instance.id
      private_ip = instance.private_ip
    }
  }
}

output "s3_prefix_list_id" {
  value = aws_vpc_endpoint.s3.prefix_list_id
}
