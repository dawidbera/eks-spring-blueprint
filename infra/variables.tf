variable "aws_region" {
  description = "AWS region in which to provision the VPC, EKS cluster, and supporting resources."
  type        = string
  default     = "us-east-1"
}

variable "environment" {
  description = "Deployment environment tag (e.g., dev, staging, prod)."
  type        = string
  default     = "dev"
}

variable "cluster_name" {
  description = "Name of the Amazon EKS cluster."
  type        = string
  default     = "project6-eks"
}

variable "cluster_version" {
  description = "Kubernetes control plane version for EKS."
  type        = string
  default     = "1.31"
}

variable "vpc_cidr" {
  description = "CIDR block for the dedicated EKS VPC."
  type        = string
  default     = "10.0.0.0/16"
}

variable "node_instance_types" {
  description = "EC2 instance types for the managed EKS node group."
  type        = list(string)
  default     = ["t3.medium"]
}

variable "node_desired_size" {
  description = "Desired number of worker nodes in the managed node group."
  type        = number
  default     = 2
}

variable "node_min_size" {
  description = "Minimum number of worker nodes in the managed node group."
  type        = number
  default     = 1
}

variable "node_max_size" {
  description = "Maximum number of worker nodes in the managed node group."
  type        = number
  default     = 4
}

variable "app_namespace" {
  description = "Kubernetes namespace hosting the Java API workload and ServiceAccount."
  type        = string
  default     = "eks-java-api"
}

variable "java_api_service_account_name" {
  description = "Kubernetes ServiceAccount name bound to the Java API IRSA role."
  type        = string
  default     = "java-api-sa"
}

variable "s3_bucket_name" {
  description = "Optional globally unique S3 bucket name. Leave null to generate a suffixed name."
  type        = string
  default     = null
}

variable "db_secret_name" {
  description = "AWS Secrets Manager secret name storing database credentials for External Secrets Operator."
  type        = string
  default     = "project6/eks-java-api/db-credentials"
}
