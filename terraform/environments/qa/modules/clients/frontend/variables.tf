variable "site_bucket_name" {
  description = "Name of the globally unique S3 website bucket. The bucket is created and deleted by Terraform via the AWS CLI."
  type        = string
  nullable    = false

  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$", var.site_bucket_name))
    error_message = "The bucket name must be a valid lowercase S3 bucket name."
  }
}

variable "aws_region" {
  description = "AWS region for static frontend delivery."
  type        = string
  default     = "us-east-1"
}

variable "upload_frontend" {
  description = "Whether to build and upload the frontend and artifacts to S3."
  type        = bool
  default     = true
}

variable "api_base_url" {
  description = "Absolute URL of the auth API, baked into the web build as VITE_API_BASE_URL."
  type        = string
  default     = ""

  validation {
    condition     = var.api_base_url == "" || can(regex("^https?://", var.api_base_url))
    error_message = "api_base_url must be empty or an absolute http(s) URL."
  }
}

variable "patients_api_base_url" {
  description = "Absolute URL of the patients API, baked into the web build as VITE_PATIENTS_API_BASE_URL."
  type        = string
  default     = ""

  validation {
    condition     = var.patients_api_base_url == "" || can(regex("^https?://", var.patients_api_base_url))
    error_message = "patients_api_base_url must be empty or an absolute http(s) URL."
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
  description = "Local path to the desktop installer. Defaults to clients/desktop/release/FORAF-DATE-Desktop-Setup-0.1.0-x64.exe."
  type        = string
  default     = ""
}
