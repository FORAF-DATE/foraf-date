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

variable "aws_region" {
  type = string
}

variable "instance_profile_name" {
  type = string
}

variable "s3_prefix_list_id" {
  type = string
}

variable "endpoints_security_group_id" {
  type = string
}

variable "frontend_instance_type" {
  type    = string
  default = "t3.micro"
}

variable "frontend_enabled" {
  type    = bool
  default = false
}

variable "frontend_artifact_bucket" {
  type = string
}

variable "frontend_artifact_prefix" {
  type     = string
  default  = null
  nullable = true
}

variable "health_check_path" {
  description = "HTTP path used by the target groups to verify each service."
  type        = string
  default     = "/actuator/health"
}

variable "grpc_port" {
  description = "Port of the MS-ServiceCatalog gRPC server."
  type        = number
  default     = 9093
}

variable "throttling_rate_limit" {
  description = "Requests per second allowed on every method of the API. Requests over the limit receive HTTP 429."
  type        = number
  default     = 100
}

variable "throttling_burst_limit" {
  description = "Extra requests accepted at once above the rate limit, on every method of the API."
  type        = number
  default     = 200
}

variable "login_throttling_rate_limit" {
  description = "Requests per second allowed on each sign-in route, lower than the general limit to slow down password guessing."
  type        = number
  default     = 5
}

variable "login_throttling_burst_limit" {
  description = "Extra requests accepted at once above the rate limit on each sign-in route."
  type        = number
  default     = 10
}

variable "internal_notices_port" {
  type        = number
  default     = 8081
  description = "Port of the internal listener that only the directory notice function may reach."
}
