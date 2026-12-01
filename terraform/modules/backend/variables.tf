variable "name" {
  type = string
}

variable "aws_region" {
  type = string
}

variable "instance_type" {
  type = string
}

variable "image_tags" {
  type = map(string)
}

variable "vpc_id" {
  type = string
}

variable "subnet_ids" {
  type = list(string)
}

variable "route_table_id" {
  type = string
}

variable "auth_private_ip" {
  type = string
}

variable "security_groups" {
  type = map(string)
}

variable "ports" {
  type = map(number)
}

variable "databases" {
  type = map(object({
    name              = string
    host              = string
    port              = number
    master_secret_arn = string
  }))
}

variable "repositories" {
  type = map(object({
    arn            = string
    name           = string
    repository_url = string
  }))
}
