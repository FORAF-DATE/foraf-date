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

variable "patients_cors_allowed_origins" {
  description = "Origins allowed to call ms-patients from a browser. Empty leaves CORS disabled."
  type        = list(string)
  default     = []
}

variable "instance_profile_name" {
  description = "Existing EC2 instance profile attached to backend instances. The Learner Lab provides LabInstanceProfile."
  type        = string
  default     = "LabInstanceProfile"
}

variable "jwt" {
  description = "RS256 JWT settings shared by Auth and Patients, with the ARN of the Auth signing key."
  type = object({
    private_key_secret_arn = string
    public_key_b64         = string
    issuer                 = string
    audience               = string
    key_id                 = string
  })
  nullable = false

  validation {
    condition = try(
      can(regex("^arn:aws:secretsmanager:[a-z0-9-]+:[0-9]{12}:secret:[A-Za-z0-9/_+=.@-]+$", var.jwt.private_key_secret_arn)) &&
      can(regex("^[A-Za-z0-9+/]+={0,2}$", var.jwt.public_key_b64)) &&
      length(var.jwt.public_key_b64) % 4 == 0 &&
      alltrue([for claim in [var.jwt.issuer, var.jwt.audience, var.jwt.key_id] : can(regex("^[A-Za-z0-9._:/@-]+$", claim))]),
      false
    )
    error_message = "Supply the QA signing secret ARN, a Base64 public key, and valid issuer, audience, and key ID values."
  }
}

variable "webhook_enabled" {
  description = "Enable the Patients-to-n8n welcome email webhook."
  type        = bool
  default     = false
}

variable "welcome_whatsapp_enabled" {
  description = "Include the patient's WhatsApp number in welcome webhook events."
  type        = bool
  default     = false
}

variable "webhook_url" {
  description = "Private n8n webhook URL used by MS-Patients."
  type        = string
  default     = ""
}

variable "webhook_runtime_secret_arn" {
  description = "Secrets Manager secret ARN containing the n8n webhook token."
  type        = string
  default     = ""
}

variable "webhook_secret_version" {
  description = "Version marker that refreshes backend instances after n8n secret rotation."
  type        = number
  default     = 0
}

variable "n8n_security_group_id" {
  description = "Optional n8n security group for MS-Patients egress."
  type        = string
  default     = null
  nullable    = true
}
variable "auth_staff_seed_secret_arn" {
  description = "Optional Secrets Manager ARN for the staff seed credentials used by ms-auth."
  type        = string
  default     = ""
}
