variable "aws_region" {
  description = "AWS region for QA."
  type        = string
  default     = "us-east-1"
}

variable "aws_account_id" {
  description = "AWS account allowed to host QA resources."
  type        = string
  default     = "590183758160"
}

variable "db_instance_class" {
  description = "RDS instance class for each QA database."
  type        = string
  default     = "db.t3.micro"
}

variable "postgres_version" {
  description = "RDS PostgreSQL engine version for QA."
  type        = string
  default     = "16.16"
}
