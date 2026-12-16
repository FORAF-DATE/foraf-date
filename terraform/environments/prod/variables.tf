variable "aws_region" {
  description = "AWS region for production."
  type        = string
  default     = "us-east-1"
}

variable "aws_account_id" {
  description = "AWS account allowed to host production resources."
  type        = string
}

variable "db_instance_class" {
  description = "RDS instance class for each production database."
  type        = string
  default     = "db.t4g.small"
}

variable "postgres_version" {
  description = "RDS PostgreSQL engine version for production."
  type        = string
  default     = "16.16"
}

variable "skip_final_snapshot" {
  description = "Skips the final RDS snapshots when the databases are destroyed."
  type        = bool
  default     = false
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
    error_message = "Provide a valid Docker tag for each backend service (ms-auth, ms-patients, ms-medical-professionals and ms-service-catalog)."
  }
}

variable "backend_instance_type" {
  description = "x86_64 EC2 type for each production backend service."
  type        = string
  default     = "t3.small"
}

variable "auth_staff_seed_secret_arn" {
  description = "Optional ARN of the Secrets Manager secret containing production staff seed passwords."
  type        = string
  default     = ""

  validation {
    condition     = var.auth_staff_seed_secret_arn == "" || can(regex("^arn:aws:secretsmanager:[a-z0-9-]+:[0-9]{12}:secret:[A-Za-z0-9/_+=.@-]+$", var.auth_staff_seed_secret_arn))
    error_message = "Use a Secrets Manager secret ARN or an empty string to disable staff seeding."
  }
}

variable "auth_cors_allowed_origins" {
  description = "Origins allowed to call ms-auth from a browser, besides the API Gateway origin that Terraform adds. The defaults cover the local web, Electron and Android clients."
  type        = list(string)
  default     = ["https://localhost", "http://localhost", "null"]
}

variable "patients_cors_allowed_origins" {
  description = "Origins allowed to call ms-patients from a browser, besides the API Gateway origin that Terraform adds. The defaults cover the local web, Electron and Android clients."
  type        = list(string)
  default     = ["https://localhost", "http://localhost", "null"]
}

variable "backend_instance_profile_name" {
  description = "Existing EC2 instance profile for backend instances. The Learner Lab provides LabInstanceProfile."
  type        = string
  default     = "LabInstanceProfile"
}

variable "jwt" {
  description = "production RS256 configuration. The dedicated Secrets Manager secret contains the Base64-encoded PKCS#8 private key as its SecretString."
  type = object({
    private_key_secret_arn = string
    public_key_b64         = string
    issuer                 = string
    audience               = string
    key_id                 = string
  })
  default = null
}

variable "n8n_enabled" {
  description = "Deploy production n8n and enable the MS-Patients welcome-email webhook."
  type        = bool
  default     = false

  validation {
    condition     = var.n8n_enabled ? (var.backend_image_tags != null || var.backend_image_tag != null) : true
    error_message = "Enable n8n only when backend image tags are configured."
  }
}

variable "n8n_instance_type" {
  description = "EC2 instance type for the production n8n service."
  type        = string
  default     = "t3.small"
}

variable "n8n_gmail_sender_email" {
  description = "Gmail address used by the production n8n welcome-email workflow."
  type        = string
  default     = null
  nullable    = true

  validation {
    condition     = var.n8n_enabled && var.n8n_welcome_email_provider == "gmail" ? can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", var.n8n_gmail_sender_email)) : true
    error_message = "Set a valid n8n_gmail_sender_email when n8n is enabled."
  }
}

variable "n8n_gmail_app_password" {
  description = "Gmail app password stored as a write-only Secrets Manager value."
  type        = string
  default     = null
  nullable    = true
  sensitive   = true

  validation {
    condition     = var.n8n_enabled && var.n8n_welcome_email_provider == "gmail" ? can(regex("\\S", var.n8n_gmail_app_password)) : true
    error_message = "Set n8n_gmail_app_password when n8n is enabled."
  }
}

variable "n8n_welcome_email_provider" {
  type    = string
  default = "gmail"

  validation {
    condition     = contains(["gmail", "outlook"], var.n8n_welcome_email_provider)
    error_message = "The n8n welcome email provider must be gmail or outlook."
  }
}

variable "n8n_outlook_credential_id" {
  type    = string
  default = ""

  validation {
    condition     = !var.n8n_enabled || var.n8n_welcome_email_provider != "outlook" || can(regex("^[A-Za-z0-9_-]+$", var.n8n_outlook_credential_id))
    error_message = "Set the production n8n Outlook credential ID when Outlook is enabled."
  }
}

variable "n8n_credentials_version" {
  description = "Version of the n8n runtime secret, derived by the deploy workflow from the n8n credential inputs."
  type        = number
  default     = 1

  validation {
    condition     = var.n8n_credentials_version >= 1
    error_message = "n8n_credentials_version must be at least 1."
  }
}

variable "n8n_outlook_bootstrap_credential" {
  description = "Optional n8n OAuth credential JSON used to seed the production Outlook credential."
  type        = string
  default     = ""
  sensitive   = true
  ephemeral   = true
}

variable "frontend_bucket_name" {
  description = "Globally unique S3 bucket for public production native-client downloads."
  type        = string
  default     = "foraf-date-prod"

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", var.frontend_bucket_name))
    error_message = "The frontend bucket name must be a valid lowercase S3 bucket name."
  }
}

variable "frontend_upload_enabled" {
  description = "Build and publish the private SPA artifact and enabled native downloads during apply. Requires backend images and an ALB."
  type        = bool
  default     = true
}

variable "frontend_native_downloads_enabled" {
  description = "Publish the prebuilt APK and Windows installer to the public downloads bucket."
  type        = bool
  default     = true
}

variable "alarm_email" {
  description = "Address that receives the alarms. Empty creates the topic without subscribers."
  type        = string
  default     = ""
}
