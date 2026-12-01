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

variable "skip_final_snapshot" {
  description = "Evita snapshots finales al destruir las RDS en QA."
  type        = bool
  default     = true
}

variable "backend_image_tag" {
  description = "Legacy shared image tag. Used only when backend_image_tags is null."
  type        = string
  default     = null
  nullable    = true

  validation {
    condition     = var.backend_image_tag == null ? true : can(regex("^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$", var.backend_image_tag))
    error_message = "The backend image tag must be a valid Docker tag."
  }
}

variable "backend_image_tags" {
  description = "Published ECR tags by backend service. Leave both image tag variables null to stage ECR without EC2."
  type        = map(string)
  default     = null

  validation {
    condition = var.backend_image_tags == null ? true : (
      toset(keys(var.backend_image_tags)) == toset(keys(local.backend_ports)) &&
      alltrue([
        for tag in values(var.backend_image_tags) : can(regex("^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$", tag))
      ])
    )
    error_message = "Provide a valid Docker tag for each backend service (ms-auth and ms-patients)."
  }
}

variable "backend_instance_type" {
  description = "x86_64 EC2 type for each QA backend service."
  type        = string
  default     = "t3.micro"
}

variable "auth_cors_allowed_origins" {
  description = "Origins allowed to call ms-auth from a browser. Empty leaves CORS disabled."
  type        = list(string)
  default     = []
}

variable "backend_instance_profile_name" {
  description = "Existing EC2 instance profile for backend instances. The Learner Lab provides LabInstanceProfile."
  type        = string
  default     = "LabInstanceProfile"
}
