variable "name" {
  type        = string
  description = "Prefix for the resource names."
}

variable "domain_name" {
  type        = string
  description = "Fully qualified domain name of the directory."
  default     = "foraf.local"
}

variable "short_name" {
  type        = string
  description = "NetBIOS name of the domain."
  default     = "FORAF"
}

variable "vpc_id" {
  type        = string
  description = "VPC that hosts the domain controllers."
}

variable "subnet_ids" {
  type        = list(string)
  description = "Exactly two private subnets in different availability zones."

  validation {
    condition     = length(var.subnet_ids) == 2
    error_message = "AWS Managed Microsoft AD needs exactly two subnets in different availability zones."
  }
}

variable "ldap_client_security_group_ids" {
  type        = map(string)
  description = "Application security groups that may reach LDAP on the directory, by service name."
  default     = {}
}

variable "vpc_cidr" {
  type        = string
  description = "Address range of the VPC; the administration instance may reach the directory inside it."
}

variable "endpoints_security_group_id" {
  type        = string
  description = "Security group of the VPC interface endpoints (Secrets Manager and SSM)."
}

variable "instance_profile_name" {
  type        = string
  description = "Instance profile of the administration instance; it must allow SSM and Secrets Manager."
}

variable "instance_type" {
  type        = string
  description = "Instance type of the Windows administration instance."
  default     = "t3.medium"
}

variable "staff_seed_secret_arn" {
  type        = string
  description = "Secret with the QA staff usernames and passwords (the AUTH_SEED_* keys)."

  validation {
    condition     = can(regex("^arn:aws:secretsmanager:", var.staff_seed_secret_arn))
    error_message = "Set auth_staff_seed_secret_arn to the staff seed secret before enabling the directory."
  }
}

variable "staff_accounts" {
  type = map(object({
    username_key = string
    password_key = string
    group        = string
  }))
  description = "Staff accounts created in the directory. The keys name the entries of the seed secret; the group is one of Administrators, Receptionists or Specialists."
  default = {
    administrator = {
      username_key = "AUTH_SEED_ADMIN_USERNAME"
      password_key = "AUTH_SEED_ADMIN_PASSWORD"
      group        = "Administrators"
    }
    receptionist = {
      username_key = "AUTH_SEED_RECEPTIONIST_USERNAME"
      password_key = "AUTH_SEED_RECEPTIONIST_PASSWORD"
      group        = "Receptionists"
    }
    ophthalmologist = {
      username_key = "AUTH_SEED_OPHTHALMOLOGIST_USERNAME"
      password_key = "AUTH_SEED_OPHTHALMOLOGIST_PASSWORD"
      group        = "Specialists"
    }
    ophthalmologist2 = {
      username_key = "AUTH_SEED_OPHTHALMOLOGIST_2_USERNAME"
      password_key = "AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD"
      group        = "Specialists"
    }
  }

  validation {
    condition     = alltrue([for account in values(var.staff_accounts) : contains(["Administrators", "Receptionists", "Specialists"], account.group)])
    error_message = "Each group must be Administrators, Receptionists or Specialists."
  }
}
