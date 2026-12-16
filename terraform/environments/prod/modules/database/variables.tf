variable "name" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "subnet_ids" {
  type = list(string)
}

variable "databases" {
  type = map(string)
}

variable "application_security_group_ids" {
  type = map(string)
}

variable "db_instance_class" {
  type = string
}

variable "postgres_version" {
  type = string
}

variable "skip_final_snapshot" {
  description = "If true, no final snapshot is created when the RDS instances are destroyed."
  type        = bool
  default     = true
}

variable "multi_az_databases" {
  description = "Database keys that run with a standby in a second availability zone."
  type        = set(string)
  default     = ["ms-auth"]
}
