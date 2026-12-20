variable "name" {
  type = string
}

variable "service_name" {
  type = string
}

variable "cluster_arn" {
  type = string
}

variable "port" {
  type = number
}

variable "grpc_port" {
  description = "Extra gRPC port exposed by the container; 0 when the service has none."
  type        = number
  default     = 0
}

variable "image" {
  description = "Image reference with digest (repository@sha256:...)."
  type        = string
}

variable "role_arn" {
  description = "Role used as both the task execution role and the task role (the lab role)."
  type        = string
}

variable "subnet_ids" {
  type = list(string)
}

variable "security_group_id" {
  description = "Security group of the service."
  type        = string
}

variable "target_group_arn" {
  description = "HTTP target group of the application load balancer (type ip)."
  type        = string
}

variable "grpc_target_group_arn" {
  description = "gRPC target group of the gRPC application load balancer (type ip, GRPC protocol version)."
  type        = string
  default     = ""
}

variable "cpu" {
  type    = number
  default = 1024
}

variable "memory" {
  description = "Fargate requires at least 2048 MiB with 1024 CPU units."
  type        = number
  default     = 2048
}

variable "desired_count" {
  description = "Tasks per service; two keep the service up while one task is replaced."
  type        = number
  default     = 2
}

variable "health_check_grace_period" {
  type    = number
  default = 180
}

variable "environment" {
  description = "Plain environment variables."
  type        = map(string)
}

variable "secrets" {
  description = "Environment variable name to Secrets Manager valueFrom (arn or arn:json-key::)."
  type        = map(string)
}

variable "cluster_name" {
  type = string
}

variable "alarm_topic_arn" {
  type = string
}

variable "load_balancer_arn_suffix" {
  description = "ARN suffix of the application load balancer, for the CloudWatch dimensions."
  type        = string
}

variable "target_group_arn_suffix" {
  description = "ARN suffix of the HTTP target group, for the CloudWatch dimensions."
  type        = string
}

variable "grpc_load_balancer_arn_suffix" {
  type    = string
  default = ""
}

variable "grpc_target_group_arn_suffix" {
  type    = string
  default = ""
}

variable "routing_ready" {
  description = "ARNs of the listener rules and listeners that route to the target groups; the service waits for them."
  type        = list(string)
  default     = []
}

variable "autoscaling_max_capacity" {
  description = "Maximum number of tasks for CPU target tracking. 0 keeps the task count fixed at desired_count."
  type        = number
  default     = 0

  validation {
    condition     = var.autoscaling_max_capacity == 0 || var.autoscaling_max_capacity >= var.autoscaling_min_capacity
    error_message = "autoscaling_max_capacity must be 0 or at least autoscaling_min_capacity."
  }
}

variable "autoscaling_min_capacity" {
  description = "Minimum number of tasks when CPU target tracking is on."
  type        = number
  default     = 1

  validation {
    condition     = var.autoscaling_min_capacity >= 1
    error_message = "autoscaling_min_capacity must be at least 1."
  }
}

variable "autoscaling_cpu_target" {
  description = "Average CPU utilization, in percent, that target tracking keeps."
  type        = number
  default     = 70
}

variable "autoscaling_scale_out_cooldown" {
  description = "Seconds to wait before adding another task."
  type        = number
  default     = 60
}

variable "autoscaling_scale_in_cooldown" {
  description = "Seconds to wait before removing a task."
  type        = number
  default     = 300
}
