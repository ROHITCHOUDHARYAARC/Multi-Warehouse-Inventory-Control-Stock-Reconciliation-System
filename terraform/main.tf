resource "aws_ecs_cluster" "this" { name = var.project_name }
resource "aws_cloudwatch_log_group" "backend" { name = "/ecs/${var.project_name}" retention_in_days = 14 }
resource "aws_ecr_repository" "backend" { name = "${var.project_name}-backend" image_tag_mutability = "IMMUTABLE" }
# Networking, RDS, Secrets Manager and the ECS task/service are intentionally supplied per environment.
# Do not place DB passwords or JWT secrets in Terraform variables or state; inject Secrets Manager ARNs at deploy time.
