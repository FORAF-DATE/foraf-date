variable "name" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "private_subnet_ids" {
  type = list(string)
}

variable "backend_security_group_ids" {
  type = map(string)
}

variable "ports" {
  type = map(number)
}

variable "instance_ids" {
  type = map(string)
}

variable "health_check_path" {
  description = "HTTP path used by the target groups to verify each service."
  type        = string
  default     = "/actuator/health"
}
