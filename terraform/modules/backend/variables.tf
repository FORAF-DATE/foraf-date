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

variable "auth_cors_allowed_origins" {
  description = "Origins allowed to call ms-auth from a browser. Empty leaves CORS disabled."
  type        = list(string)
  default     = []
}

variable "instance_profile_name" {
  description = "Existing EC2 instance profile attached to backend instances. The Learner Lab provides LabInstanceProfile."
  type        = string
  default     = "LabInstanceProfile"
}
