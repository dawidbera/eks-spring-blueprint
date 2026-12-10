resource "random_password" "db_password" {
  length           = 24
  special          = true
  override_special = "!#$%&*()-_=+[]{}<>:?"
}

resource "aws_secretsmanager_secret" "db_credentials" {
  name                    = var.db_secret_name
  description             = "Database credentials synchronized into EKS via External Secrets Operator."
  recovery_window_in_days = 0
}

resource "aws_secretsmanager_secret_version" "db_credentials" {
  secret_id = aws_secretsmanager_secret.db_credentials.id
  secret_string = jsonencode({
    host     = "postgres.${var.app_namespace}.svc.cluster.local"
    port     = "5432"
    dbname   = "appdb"
    username = "app_user"
    password = random_password.db_password.result
  })
}

resource "helm_release" "external_secrets" {
  name             = "external-secrets"
  repository       = "https://charts.external-secrets.io"
  chart            = "external-secrets"
  version          = "0.14.3"
  namespace        = "external-secrets"
  create_namespace = true

  wait    = true
  timeout = 600

  set {
    name  = "installCRDs"
    value = "true"
  }

  set {
    name  = "serviceAccount.create"
    value = "true"
  }

  set {
    name  = "serviceAccount.name"
    value = "external-secrets"
  }

  set {
    name  = "serviceAccount.annotations.eks\\.amazonaws\\.com/role-arn"
    value = aws_iam_role.external_secrets_irsa.arn
  }

  depends_on = [
    module.eks,
    aws_iam_role_policy_attachment.external_secrets,
  ]
}
