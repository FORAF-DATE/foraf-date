variable "name" {
  type = string
}

variable "vpc_cidr" {
  type = string
}

variable "application_services" {
  type = set(string)
}
