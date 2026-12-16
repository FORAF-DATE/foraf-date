variable "name" {
  description = "Project name prefix"
  type        = string
}

variable "aws_region" {
  description = "AWS region"
  type        = string
}

variable "instance_type" {
  description = "EC2 instance type"
  type        = string
  default     = "t3.micro"
}

variable "subnet_ids" {
  description = "Private subnet IDs for ASG placement"
  type        = list(string)
}

variable "security_group_id" {
  description = "Security group ID for backend instances"
  type        = string
}

variable "instance_profile_name" {
  description = "EC2 instance profile name"
  type        = string
}

variable "service_name" {
  description = "Microservice name (e.g., ms-auth, ms-patients)"
  type        = string
}

variable "port" {
  description = "Container port for the microservice"
  type        = number
}

variable "image_repository_url" {
  description = "ECR repository URL"
  type        = string
}

variable "image_digest" {
  description = "Docker image digest"
  type        = string
}

variable "database_name" {
  description = "Database name for the microservice"
  type        = string
}

variable "database_host" {
  description = "Database host endpoint"
  type        = string
}

variable "database_port" {
  description = "Database port"
  type        = number
  default     = 5432
}

variable "secret_ids" {
  description = "Secrets this service reads at startup, by a fixed name; a new version replaces its instance"
  type        = map(string)
  default     = {}
}

variable "database_master_secret_arn" {
  description = "Secrets Manager ARN for database credentials"
  type        = string
}

variable "auth_base_url" {
  description = "Internal load balancer URL used by ms-patients to call ms-auth"
  type        = string
  default     = ""
}

variable "redis_host" {
  description = "Shared Redis address; empty for services that do not use it"
  type        = string
  default     = ""
}

variable "redis_port" {
  description = "Shared Redis port"
  type        = number
  default     = 0
}

variable "rabbitmq_host" {
  description = "Shared RabbitMQ address; empty for services that do not use it"
  type        = string
  default     = ""
}

variable "rabbitmq_secret_arn" {
  description = "Secrets Manager ARN of the RabbitMQ credentials"
  type        = string
  default     = ""
}

variable "internal_base_url" {
  description = "Internal load balancer URL that MedicalProfessionals and ServiceCatalog use to call each other"
  type        = string
  default     = ""
}

variable "target_group_arn" {
  description = "Target Group ARN to attach ASG instances"
  type        = string
}

variable "jwt_private_key_secret_arn" {
  description = "Secrets Manager ARN for JWT private key"
  type        = string
  default     = ""
}

variable "jwt_public_key_b64" {
  description = "Base64-encoded public key"
  type        = string
  default     = ""
}

variable "jwt_issuer" {
  description = "JWT issuer"
  type        = string
  default     = ""
}

variable "jwt_audience" {
  description = "JWT audience"
  type        = string
  default     = ""
}

variable "jwt_key_id" {
  description = "JWT key ID"
  type        = string
  default     = ""
}

variable "auth_staff_seed_secret_arn" {
  description = "Secrets Manager ARN for staff seed passwords"
  type        = string
  default     = ""
}

variable "auth_cors_allowed_origins" {
  description = "CORS allowed origins for ms-auth"
  type        = list(string)
  default     = []
}

variable "patients_cors_allowed_origins" {
  description = "CORS allowed origins for ms-patients"
  type        = list(string)
  default     = []
}

variable "webhook_enabled" {
  description = "Enable webhook for ms-patients"
  type        = bool
  default     = false
}

variable "webhook_url" {
  description = "Webhook URL for ms-patients"
  type        = string
  default     = ""
}

variable "webhook_runtime_secret_arn" {
  description = "Runtime secret ARN for webhook"
  type        = string
  default     = ""
}

variable "webhook_secret_version" {
  description = "Secret version for webhook"
  type        = number
  default     = 0
}

variable "min_size" {
  description = "Minimum number of instances in ASG"
  type        = number
  default     = 2
}

variable "desired_capacity" {
  description = "Desired number of instances in ASG"
  type        = number
  default     = 2
}

variable "max_size" {
  description = "Maximum number of instances in ASG"
  type        = number
  default     = 4
}

variable "health_check_grace_period" {
  description = "Health check grace period in seconds"
  type        = number
  default     = 60
}

variable "health_check_type" {
  description = "Health check type: ELB or EC2"
  type        = string
  default     = "ELB"
}

variable "alarm_topic_arn" {
  description = "SNS topic that receives the service alarms."
  type        = string
}

variable "grpc_address" {
  description = "host:port of the MS-ServiceCatalog gRPC load balancer; only MS-MedicalProfessionals uses it."
  type        = string
  default     = ""
}

variable "grpc_target_group_arn" {
  description = "Extra target group for the gRPC port; only MS-ServiceCatalog has one."
  type        = string
  default     = ""
}

variable "ebs_kms_key_arn" {
  description = "Customer-managed KMS key that encrypts the root volume; its policy must allow the Auto Scaling service-linked role."
  type        = string
}
