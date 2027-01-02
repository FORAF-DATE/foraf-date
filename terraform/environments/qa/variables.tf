variable "aws_region" {
  description = "AWS region for QA."
  type        = string
  default     = "us-east-1"
}

variable "aws_account_id" {
  description = "AWS account allowed to host QA resources."
  type        = string
  default     = ""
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
    error_message = "Provide a valid Docker tag for each backend service (ms-auth, ms-patients, ms-medical-professionals, ms-service-catalog, ms-appointments, ms-payments, ms-medical-records and ms-clinical-orders)."
  }
}

variable "auth_staff_seed_secret_arn" {
  description = "Optional ARN of the Secrets Manager secret containing QA staff seed passwords."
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
  description = "QA RS256 configuration. The dedicated Secrets Manager secret contains the Base64-encoded PKCS#8 private key as its SecretString."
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
  description = "Deploy QA n8n and enable the MS-Patients welcome-email webhook."
  type        = bool
  default     = false

  validation {
    condition     = var.n8n_enabled ? (var.backend_image_tags != null || var.backend_image_tag != null) : true
    error_message = "Enable n8n only when backend image tags are configured."
  }
}

variable "n8n_instance_type" {
  description = "EC2 instance type for the QA n8n service. n8n 2.x runs out of memory on a t3.micro (about 1 GiB), so the default has 2 GiB."
  type        = string
  default     = "t3.small"
}

variable "n8n_gmail_sender_email" {
  description = "Gmail address used by the QA n8n welcome-email workflow."
  type        = string
  default     = null
  nullable    = true

  validation {
    condition     = var.n8n_enabled ? can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", var.n8n_gmail_sender_email)) : true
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
    condition     = var.n8n_enabled ? can(regex("\\S", var.n8n_gmail_app_password)) : true
    error_message = "Set n8n_gmail_app_password when n8n is enabled."
  }
}

variable "n8n_hotmail_outlook_sender_email" {
  description = "Outlook or Hotmail address used by the QA n8n welcome-email workflow."
  type        = string
  default     = null
  nullable    = true

  validation {
    condition     = var.n8n_enabled ? can(regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", var.n8n_hotmail_outlook_sender_email)) : true
    error_message = "Set a valid n8n_hotmail_outlook_sender_email when n8n is enabled."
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
  description = "Optional n8n OAuth credential JSON used to seed the QA Outlook credential."
  type        = string
  default     = ""
  sensitive   = true
  ephemeral   = true
}

variable "frontend_bucket_name" {
  description = "Globally unique S3 bucket for public QA native-client downloads."
  type        = string
  default     = "foraf-date-qa"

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

variable "enable_directory" {
  type        = bool
  description = "Create the AWS Managed Microsoft AD directory for the staff. It is billed per hour and takes 20 to 40 minutes to create, so it stays off unless it is needed."
  default     = false
}

variable "throttling_rate_limit" {
  description = "Requests per second allowed on every method of the QA API. Requests over the limit receive HTTP 429."
  type        = number
  default     = 100
}

variable "throttling_burst_limit" {
  description = "Extra requests accepted at once above the rate limit on every method of the QA API."
  type        = number
  default     = 200
}

variable "login_throttling_rate_limit" {
  description = "Requests per second allowed on each sign-in route. Lower than the general limit to slow down password guessing."
  type        = number
  default     = 5
}

variable "login_throttling_burst_limit" {
  description = "Extra requests accepted at once above the rate limit on each sign-in route."
  type        = number
  default     = 10
}

variable "pay_stripe_secret_key" {
  description = "Stripe test secret key (sk_test_...). Written only to Secrets Manager."
  type        = string
  default     = ""
  sensitive   = true
  ephemeral   = true
}

variable "pay_stripe_webhook_secret" {
  description = "Signing secret of the Stripe webhook that calls QA (whsec_...). Written only to Secrets Manager."
  type        = string
  default     = ""
  sensitive   = true
  ephemeral   = true
}

variable "pay_stripe_publishable_key" {
  description = "Stripe test publishable key (pk_test_...), baked into the web build. It is public."
  type        = string
  default     = ""
}

variable "pay_stripe_credentials_version" {
  description = "Raise it to write the Stripe keys again. The deploy workflow derives it from the keys."
  type        = number
  default     = 1
}

variable "bastion_allowed_cidrs" {
  description = "Administrator addresses allowed to SSH into the bastion, as x.x.x.x/32. Empty creates no bastion."
  type        = set(string)
  default     = []

  validation {
    condition     = alltrue([for cidr in var.bastion_allowed_cidrs : can(cidrhost(cidr, 0)) && !endswith(cidr, "/0")])
    error_message = "Use specific CIDR blocks; the bastion is never open to the whole internet."
  }
}

variable "bastion_public_key" {
  description = "SSH public key of the bastion administrator. Empty creates no bastion."
  type        = string
  default     = ""
}
