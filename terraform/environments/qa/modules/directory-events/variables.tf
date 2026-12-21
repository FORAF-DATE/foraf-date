variable "name" {
  type        = string
  description = "Prefix for the resource names."
}

variable "directory_id" {
  type        = string
  description = "Directory whose security log is read."
}

variable "vpc_id" {
  type        = string
  description = "VPC that hosts the function."
}

variable "subnet_ids" {
  type        = list(string)
  description = "Private subnets of the function."
}

variable "alb_security_group_id" {
  type        = string
  description = "Security group of the internal load balancer."
}

variable "endpoints_security_group_id" {
  type        = string
  description = "Security group of the VPC interface endpoints (Secrets Manager)."
}

variable "notice_url" {
  type        = string
  description = "Internal MS-Auth URL that receives the directory notices."
}

variable "notice_port" {
  type        = number
  description = "Port of the internal listener that serves notice_url."
}

variable "role_arn" {
  type        = string
  description = "Role of the function (the lab role)."
}

variable "alarm_topic_arn" {
  type        = string
  description = "SNS topic that receives the alarms."
}
