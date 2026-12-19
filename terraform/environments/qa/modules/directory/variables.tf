variable "name" {
  type        = string
  description = "Prefix for the resource names."
}

variable "domain_name" {
  type        = string
  description = "Fully qualified domain name of the directory."
  default     = "foraf.local"
}

variable "short_name" {
  type        = string
  description = "NetBIOS name of the domain."
  default     = "FORAF"
}

variable "vpc_id" {
  type        = string
  description = "VPC that hosts the domain controllers."
}

variable "subnet_ids" {
  type        = list(string)
  description = "Exactly two private subnets in different availability zones."

  validation {
    condition     = length(var.subnet_ids) == 2
    error_message = "AWS Managed Microsoft AD needs exactly two subnets in different availability zones."
  }
}

variable "ldap_client_security_group_ids" {
  type        = map(string)
  description = "Application security groups that may reach LDAP on the directory, by service name."
  default     = {}
}
