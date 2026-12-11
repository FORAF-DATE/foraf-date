variable "name" {
  type = string
}

variable "aws_region" {
  type = string
}

variable "instance_type" {
  type = string
}

variable "instance_profile_name" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "public_subnet_id" {
  type = string
}

variable "public_subnet_availability_zone" {
  type = string
}

variable "private_ip" {
  type = string
}

variable "ms_patients_security_group_id" {
  type = string
}

variable "gmail_sender_email" {
  type = string
}

variable "gmail_app_password" {
  type      = string
  sensitive = true
}

variable "credentials_version" {
  type = number
}

variable "welcome_email_provider" {
  type = string
}

variable "outlook_credential_id" {
  type = string
}

variable "outlook_bootstrap_credential" {
  type      = string
  sensitive = true
  ephemeral = true
}
