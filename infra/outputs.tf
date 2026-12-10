output "vpc_id" {
  description = "ID of the VPC hosting the EKS cluster."
  value       = module.vpc.vpc_id
}

output "private_subnet_ids" {
  description = "Private subnet IDs used by EKS worker nodes."
  value       = module.vpc.private_subnets
}

output "public_subnet_ids" {
  description = "Public subnet IDs used by internet-facing ALBs and NAT gateway."
  value       = module.vpc.public_subnets
}

output "cluster_name" {
  description = "EKS cluster name."
  value       = module.eks.cluster_name
}

output "cluster_endpoint" {
  description = "EKS control plane API server endpoint."
  value       = module.eks.cluster_endpoint
}

output "cluster_certificate_authority_data" {
  description = "Base64-encoded CA certificate for the EKS cluster."
  value       = module.eks.cluster_certificate_authority_data
  sensitive   = true
}

output "oidc_provider_arn" {
  description = "ARN of the IAM OIDC provider used for IRSA."
  value       = module.eks.oidc_provider_arn
}

output "oidc_provider" {
  description = "OIDC issuer host/path without https:// prefix."
  value       = module.eks.oidc_provider
}

output "s3_bucket_name" {
  description = "Name of the S3 bucket accessed by the Java API pods via IRSA."
  value       = aws_s3_bucket.app_data.bucket
}

output "java_api_irsa_role_arn" {
  description = "IAM Role ARN annotated on the Java API Kubernetes ServiceAccount."
  value       = aws_iam_role.java_api_irsa.arn
}

output "alb_controller_irsa_role_arn" {
  description = "IAM Role ARN used by the AWS Load Balancer Controller."
  value       = aws_iam_role.alb_controller_irsa.arn
}

output "external_secrets_irsa_role_arn" {
  description = "IAM Role ARN used by the External Secrets Operator."
  value       = aws_iam_role.external_secrets_irsa.arn
}

output "db_secret_arn" {
  description = "ARN of the AWS Secrets Manager secret containing database credentials."
  value       = aws_secretsmanager_secret.db_credentials.arn
}
