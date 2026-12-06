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

variable "welcome_whatsapp_enabled" {
  type = bool
}

variable "whatsapp_access_token" {
  type      = string
  sensitive = true
}

variable "whatsapp_phone_number_id" {
  type = string
}

variable "whatsapp_graph_api_version" {
  type = string
}

variable "whatsapp_template_name" {
  type = string
}

variable "whatsapp_template_language" {
  type = string
}

variable "whatsapp_test_recipient" {
  type = string
}

variable "credentials_version" {
  type = number
}
