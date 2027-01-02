variable "site_bucket_name" {
  description = "Name of the S3 bucket for public native-client downloads. The bucket is created and deleted via the AWS CLI."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", var.site_bucket_name))
    error_message = "The bucket name must be a valid lowercase S3 bucket name."
  }
}

variable "artifact_bucket_name" {
  description = "Name of the private S3 bucket used to store versioned frontend build artifacts."
  type        = string
  nullable    = false
}

variable "artifact_reader_role_arn" {
  description = "IAM role ARN allowed to read the private frontend build artifacts."
  type        = string
  nullable    = false
}

variable "aws_region" {
  description = "AWS region for frontend artifacts and downloads."
  type        = string
  default     = "us-east-1"
}

variable "upload_frontend" {
  description = "Whether to build and upload the frontend artifact and enabled native downloads."
  type        = bool
  default     = true
}

variable "api_base_url" {
  description = "Relative path or absolute URL of the auth API, baked into the web build as VITE_API_BASE_URL."
  type        = string
  default     = ""

  validation {
    condition     = var.api_base_url == "" || can(regex("^(/|https?://)", var.api_base_url))
    error_message = "api_base_url must be empty, a relative path, or an absolute http(s) URL."
  }
}

variable "catalog_api_base_url" {
  description = "Relative path or absolute URL of the /api/v1 base of the catalog, baked into the web build as VITE_CATALOG_API_BASE_URL."
  type        = string
  default     = ""
}

variable "appointments_api_base_url" {
  description = "Relative path or absolute URL of the appointments API, baked into the web build as VITE_APPOINTMENTS_API_BASE_URL."
  type        = string
  default     = ""
}

variable "records_api_base_url" {
  description = "Relative path or absolute URL of the medical records API, baked into the web build as VITE_RECORDS_API_BASE_URL."
  type        = string
  default     = ""
}

variable "orders_api_base_url" {
  description = "Relative path or absolute URL of the clinical orders API, baked into the web build as VITE_ORDERS_API_BASE_URL."
  type        = string
  default     = ""
}

variable "patients_api_base_url" {
  description = "Relative path or absolute URL of the patients API, baked into the web build as VITE_PATIENTS_API_BASE_URL."
  type        = string
  default     = ""

  validation {
    condition     = var.patients_api_base_url == "" || can(regex("^(/|https?://)", var.patients_api_base_url))
    error_message = "patients_api_base_url must be empty, a relative path, or an absolute http(s) URL."
  }
}

variable "web_base_path" {
  description = "Base path at which the web frontend is mounted, including leading and trailing slashes."
  type        = string
  default     = "/"

  validation {
    condition     = startswith(var.web_base_path, "/") && endswith(var.web_base_path, "/")
    error_message = "web_base_path must start and end with a slash."
  }
}

variable "upload_android_apk" {
  description = "Whether to upload the Android APK. The file must exist when enabled."
  type        = bool
  default     = true
}

variable "android_apk_path" {
  description = "Local path to the Android APK. Defaults to clients/android/app/build/outputs/apk/debug/app-debug.apk."
  type        = string
  default     = ""
}

variable "upload_desktop_installer" {
  description = "Whether to upload the desktop installer. The file must exist when enabled."
  type        = bool
  default     = true
}

variable "desktop_installer_path" {
  description = "Local path to the desktop installer. Defaults to clients/desktop/release/FORAF-DATE-Desktop-Setup-1.0.0-x64.exe."
  type        = string
  default     = ""
}

variable "payments_api_base_url" {
  description = "Relative path or absolute URL of the payments API, baked into the web build as VITE_PAYMENTS_API_BASE_URL."
  type        = string
  default     = ""
}

variable "stripe_publishable_key" {
  description = "Stripe publishable key, baked into the web build as VITE_STRIPE_PUBLISHABLE_KEY. It is public."
  type        = string
  default     = ""
}
