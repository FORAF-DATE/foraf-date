variable "name" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "subnet_id" {
  type        = string
  description = "Public subnet of the bastion."
}

variable "allowed_cidrs" {
  type        = set(string)
  description = "Addresses of the administrators allowed to reach SSH."
}

variable "public_key" {
  type        = string
  description = "SSH public key of the administrator."
}

variable "instance_type" {
  type    = string
  default = "t3.micro"
}

variable "targets" {
  type = map(object({
    security_group_id = string
    port              = number
  }))
  description = "Private services the bastion may reach, by name."
}
