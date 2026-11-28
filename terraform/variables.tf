variable "aws_region" { type = string default = "ap-south-1" }
variable "project_name" { type = string default = "inventory-soa" }
variable "container_image" { type = string description = "Immutable backend image URI, normally from ECR." }
