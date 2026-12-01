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
  description = "Si es true, no se crea snapshot final al destruir las RDS."
  type        = bool
  default     = true
}
