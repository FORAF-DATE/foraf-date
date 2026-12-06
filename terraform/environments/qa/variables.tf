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
  description = "Origins allowed to call ms-auth from a browser. Empty leaves CORS disabled."
  type        = list(string)
  default     = []
}

variable "patients_cors_allowed_origins" {
  description = "Origins allowed to call ms-patients from a browser. Empty leaves CORS disabled."
  type        = list(string)
  default     = []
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

variable "welcome_whatsapp_enabled" {
  description = "Enable the WhatsApp welcome message through the QA n8n workflow."
  type        = bool
  default     = false

  validation {
    condition     = !var.welcome_whatsapp_enabled || var.n8n_enabled
    error_message = "Enable n8n before enabling the WhatsApp welcome message."
  }
}

variable "n8n_instance_type" {
  description = "EC2 instance type for the QA n8n service."
  type        = string
  default     = "t3.micro"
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

variable "whatsapp_access_token" {
  description = "Meta System User access token stored only in the n8n runtime Secrets Manager secret."
  type        = string
  default     = ""
  sensitive   = true

  validation {
    condition = (
      (var.whatsapp_access_token == "" || can(regex("^\\S+$", var.whatsapp_access_token))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_access_token != "")
    )
    error_message = "Set whatsapp_access_token when the WhatsApp welcome message is enabled."
  }
}

variable "whatsapp_phone_number_id" {
  description = "Meta WhatsApp Cloud API phone number ID."
  type        = string
  default     = ""

  validation {
    condition = (
      (var.whatsapp_phone_number_id == "" || can(regex("^[0-9]+$", var.whatsapp_phone_number_id))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_phone_number_id != "")
    )
    error_message = "Set a numeric whatsapp_phone_number_id when the WhatsApp welcome message is enabled."
  }
}

variable "whatsapp_graph_api_version" {
  description = "Meta Graph API version used by the WhatsApp Cloud API."
  type        = string
  default     = ""

  validation {
    condition = (
      (var.whatsapp_graph_api_version == "" || can(regex("^v[0-9]+\\.[0-9]+$", var.whatsapp_graph_api_version))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_graph_api_version != "")
    )
    error_message = "Set whatsapp_graph_api_version in the form vNN.N when the WhatsApp welcome message is enabled."
  }
}

variable "whatsapp_template_name" {
  description = "Approved Meta WhatsApp message template name."
  type        = string
  default     = ""

  validation {
    condition = (
      (var.whatsapp_template_name == "" || can(regex("^[a-z0-9_]+$", var.whatsapp_template_name))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_template_name != "")
    )
    error_message = "Set a valid whatsapp_template_name when the WhatsApp welcome message is enabled."
  }
}

variable "whatsapp_template_language" {
  description = "Exact language code assigned to the approved WhatsApp template."
  type        = string
  default     = ""

  validation {
    condition = (
      (var.whatsapp_template_language == "" || can(regex("^[a-z]{2}(?:_(?:[A-Z]{2}|[0-9]{3}))?$", var.whatsapp_template_language))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_template_language != "")
    )
    error_message = "Set the exact whatsapp_template_language when the WhatsApp welcome message is enabled."
  }
}

variable "whatsapp_test_recipient" {
  description = "QA-only Ecuadorian WhatsApp recipient allowed by the n8n workflow."
  type        = string
  default     = ""

  validation {
    condition = (
      (var.whatsapp_test_recipient == "" || can(regex("^5939[0-9]{8}$", var.whatsapp_test_recipient))) &&
      (!var.welcome_whatsapp_enabled || var.whatsapp_test_recipient != "")
    )
    error_message = "Set whatsapp_test_recipient as 5939XXXXXXXX when the WhatsApp welcome message is enabled."
  }
}

variable "n8n_credentials_version" {
  description = "Version marker for writing n8n Gmail, WhatsApp, and webhook credentials to Secrets Manager."
  type        = number
  default     = 2

  validation {
    condition     = var.n8n_credentials_version >= 1
    error_message = "n8n_credentials_version must be at least 1."
  }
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
