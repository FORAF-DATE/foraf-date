variable "name" {
  type = string
}

variable "vpc_cidr" {
  type = string
}

variable "application_services" {
  type = set(string)
}

variable "extra_interface_endpoints" {
  type        = set(string)
  description = "Additional interface endpoints (for example the SSM ones for the directory administration instance)."
  default     = []
}
