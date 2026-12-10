# Managed Kubernetes (EKS) Blueprint — Spring Boot API

Production-oriented blueprint for running a containerized Spring Boot Java API on **Amazon EKS** with **Terraform**, **IRSA** (IAM Roles for Service Accounts), **AWS Load Balancer Controller**, **External Secrets Operator** (AWS Secrets Manager sync), and direct **Pod-to-S3** connectivity, paired with a reproducible local **k3d** end-to-end verification suite.

> [!NOTE]
> Because local AWS emulators do not natively provide full EKS control planes or AWS Application Load Balancers, Terraform validates the AWS infrastructure offline (`fmt`/`validate`), while runtime Kubernetes flows (Ingress, `ClusterIP` Service, External Secrets sync, and Pod-to-S3 reads/writes) are verified locally inside a temporary `k3d` cluster.

## Demo

![EKS Blueprint Verification Demo](docs/assets/demo.gif)

Recorded reproducibly from [docs/vhs/demo.tape](docs/vhs/demo.tape).

---

## Architecture

```mermaid
flowchart LR
  Client["Internet Client"] --> ALB["AWS Application Load Balancer"]
  subgraph VPC["AWS VPC (10.0.0.0/16)"]
    subgraph PublicSubnets["Public Subnets (2 AZs)"]
      ALB
      NAT["NAT Gateway"]
    end
    subgraph PrivateSubnets["Private Subnets (2 AZs)"]
      subgraph EKS["Amazon EKS Cluster (1.31)"]
        Ingress["Ingress (class: alb)"]
        Service["Service: java-api (ClusterIP :80 -> :8080)"]
        Pods["Deployment: java-api (2 Replicas)\nServiceAccount: java-api-sa"]
        ALBCtrl["AWS Load Balancer Controller\n(kube-system)"]
        ESO["External Secrets Operator\n(external-secrets)"]
        K8sSecret["K8s Secret: java-api-db-secret"]
        OIDC["EKS OIDC Provider"]
      end
    end
  end

  SM["AWS Secrets Manager\n(project6/eks-java-api/db-credentials)"]
  S3["Amazon S3 Bucket\n(project6-eks-data-*)"]
  IAM["IAM Roles (IRSA)\n- java-api-irsa\n- alb-controller-irsa\n- external-secrets-irsa"]

  ALB -->|"IP target mode"| Pods
  Ingress -.->|"reconciled by"| ALBCtrl
  Ingress --> Service --> Pods
  ESO -->|"reads via IRSA"| SM
  ESO -->|"syncs"| K8sSecret
  K8sSecret -->|"envFrom"| Pods
  Pods -->|"AWS SDK v2 + IRSA"| S3
  Pods -.->|"STS AssumeRoleWithWebIdentity"| OIDC
  ALBCtrl -.->|"STS AssumeRoleWithWebIdentity"| OIDC
  ESO -.->|"STS AssumeRoleWithWebIdentity"| OIDC
  OIDC --- IAM
  PrivateSubnets -->|"outbound AWS API"| NAT
```

---

## Runtime Flow (IRSA, External Secrets, and Ingress-to-S3)

```mermaid
sequenceDiagram
  autonumber
  participant TF as Terraform
  participant SM as AWS Secrets Manager
  participant ESO as External Secrets Operator
  participant K8s as Kubernetes API
  participant ALB as AWS ALB / Ingress
  participant Pod as Java API Pod (java-api-sa)
  participant STS as AWS STS (OIDC)
  participant S3 as Amazon S3

  TF->>SM: Provision secret (host, port, dbname, username, password)
  ESO->>STS: AssumeRoleWithWebIdentity (external-secrets-irsa)
  STS-->>ESO: Temporary AWS credentials
  ESO->>SM: GetSecretValue (project6/eks-java-api/db-credentials)
  ESO->>K8s: Create/sync Secret java-api-db-secret
  K8s->>Pod: Inject ConfigMap + java-api-db-secret via envFrom
  ALB->>Pod: GET /actuator/health/readiness
  Pod-->>ALB: 200 OK {"status":"UP"}
  ALB->>Pod: PUT /api/v1/s3/objects/{key}
  Pod->>STS: AssumeRoleWithWebIdentity (projected OIDC token)
  STS-->>Pod: Temporary S3 credentials (java-api-irsa)
  Pod->>S3: PutObject (bucket, key, payload)
  S3-->>Pod: 200 OK (ETag)
  Pod-->>ALB: 201 Created {"bucket":...,"key":...,"etag":...}
```

---

## Repository Structure

```text
.
├── Makefile                         # Build, test, Terraform, Kustomize, Helm, and k3d verify targets
├── backend/                         # Spring Boot 3.4 (Java 21) REST API + AWS SDK v2 S3 client
│   ├── Dockerfile                   # Multi-stage Maven build + non-root Temurin JRE runtime
│   ├── pom.xml
│   └── src/
├── charts/java-api/                 # Parameterized Helm chart (Deployment, Service, Ingress, SA, ExternalSecret)
├── docs/
│   ├── assets/demo.gif              # Rendered VHS terminal demo
│   └── vhs/demo.tape                # Reproducible VHS script
├── infra/                           # Terraform VPC, EKS, IRSA, S3, ALB Controller, and External Secrets
├── k8s/
│   ├── base/                        # Base Kustomize manifests (EKS / ALB / AWS Secrets Manager)
│   └── overlays/local/              # Local k3d overlay (Traefik Ingress, Moto S3, Fake SecretStore)
└── scripts/verify-local.sh          # End-to-end k3d verification script
```

---

## API Contracts

Base path: `http://<host>` (container listens on `8080`, `ClusterIP` Service exposes port `80`).

### Endpoints

| Method | Path | Description | Success Status |
| :--- | :--- | :--- | :--- |
| `GET` | `/actuator/health/liveness` | Kubernetes liveness probe | `200 OK` |
| `GET` | `/actuator/health/readiness` | Kubernetes readiness probe | `200 OK` |
| `GET` | `/api/v1/info` | Service metadata, pod hostname, AWS region, S3 bucket, and DB configuration state | `200 OK` |
| `GET` | `/api/v1/db/status` | Sanitized DB connection settings sourced from `DB_*` env vars (never returns `DB_PASSWORD`) | `200 OK` |
| `GET` | `/api/v1/s3/health` | Executes S3 `HeadBucket` using IRSA or configured local S3 endpoint | `200 OK` |
| `GET` | `/api/v1/s3/objects` | Lists up to 100 objects in the configured S3 bucket | `200 OK` |
| `PUT` | `/api/v1/s3/objects/{key}` | Uploads a UTF-8 plain-text payload (`@RequestBody String`) to S3 | `201 Created` |
| `GET` | `/api/v1/s3/objects/{key}` | Downloads a UTF-8 text object from S3 | `200 OK` |

### Sample Payloads

**`GET /api/v1/db/status`**
```json
{
  "host": "postgres.eks-java-api.svc.cluster.local",
  "port": 5432,
  "database": "appdb",
  "username": "app_user",
  "passwordConfigured": true,
  "status": "CONFIGURED"
}
```

**`GET /api/v1/s3/objects`**
```json
{
  "bucket": "project6-eks-data",
  "count": 1,
  "objects": [
    {
      "key": "k3d-e2e.txt",
      "size": 18,
      "lastModified": "2026-12-10T22:19:52Z"
    }
  ]
}
```

### Error Format

Handled by `GlobalExceptionHandler`:
- Missing S3 key (`NoSuchKeyException`) -> `404 Not Found`
- AWS SDK / S3 connectivity error (`SdkException`) -> `502 Bad Gateway`
- Blank path or body validation failure (`ConstraintViolationException`) -> `400 Bad Request`

```json
{
  "timestamp": "2026-12-10T22:19:52.123456Z",
  "status": 404,
  "error": "S3 object not found",
  "detail": "..."
}
```

---

## Terraform Infrastructure (`infra/`)

### Resources Provisioned

- `vpc.tf`: Multi-AZ VPC (`terraform-aws-modules/vpc/aws`) with public/private subnets, single NAT Gateway, and `kubernetes.io/role/elb` / `kubernetes.io/role/internal-elb` discovery tags.
- `eks.tf`: Managed EKS cluster (`terraform-aws-modules/eks/aws`) with OIDC provider (`enable_irsa = true`), core addons (`coredns`, `eks-pod-identity-agent`, `kube-proxy`, `vpc-cni`), and an `AL2023_x86_64_STANDARD` managed node group.
- `s3.tf`: Private S3 bucket with versioning, AES-256 server-side encryption, and full public access block.
- `irsa.tf`: Least-privilege IAM policies and OIDC trust roles for:
  - `eks-java-api:java-api-sa` (S3 bucket list/read/write/delete)
  - `kube-system:aws-load-balancer-controller` (ALB/TargetGroup/SecurityGroup lifecycle)
  - `external-secrets:external-secrets` (Secrets Manager read access)
- `alb_controller.tf`: `helm_release` installing `aws-load-balancer-controller` (`1.11.0`) wired to its IRSA role and VPC ID.
- `external_secrets.tf`: Secrets Manager secret (`project6/eks-java-api/db-credentials`) and `helm_release` installing `external-secrets` (`0.14.3`) wired to its IRSA role.

### Inputs (`infra/variables.tf`)

| Variable | Type | Default | Description |
| :--- | :--- | :--- | :--- |
| `aws_region` | `string` | `"us-east-1"` | Target AWS region |
| `environment` | `string` | `"dev"` | Deployment environment tag |
| `cluster_name` | `string` | `"project6-eks"` | EKS cluster name |
| `cluster_version` | `string` | `"1.31"` | Kubernetes control plane version |
| `vpc_cidr` | `string` | `"10.0.0.0/16"` | Dedicated EKS VPC CIDR block |
| `node_instance_types` | `list(string)` | `["t3.medium"]` | Managed node group EC2 instance types |
| `node_desired_size` | `number` | `2` | Desired worker node count |
| `node_min_size` | `number` | `1` | Minimum worker node count |
| `node_max_size` | `number` | `4` | Maximum worker node count |
| `app_namespace` | `string` | `"eks-java-api"` | Workload namespace |
| `java_api_service_account_name` | `string` | `"java-api-sa"` | ServiceAccount bound to the Java API IRSA role |
| `s3_bucket_name` | `string` | `null` | Optional S3 bucket name (auto-suffixed when `null`) |
| `db_secret_name` | `string` | `"project6/eks-java-api/db-credentials"` | Secrets Manager secret name for DB credentials |

### Outputs (`infra/outputs.tf`)

- Network & cluster: `vpc_id`, `private_subnet_ids`, `public_subnet_ids`, `cluster_name`, `cluster_endpoint`, `cluster_certificate_authority_data` (sensitive)
- Federation & IAM: `oidc_provider_arn`, `oidc_provider`, `java_api_irsa_role_arn`, `alb_controller_irsa_role_arn`, `external_secrets_irsa_role_arn`
- Storage & secrets: `s3_bucket_name`, `db_secret_arn`

---

## Kubernetes Manifests & Helm Chart

- **Base manifests (`k8s/base/`):**
  - `namespace.yaml`: Creates `eks-java-api`.
  - `serviceaccount.yaml`: `java-api-sa` annotated with `eks.amazonaws.com/role-arn`.
  - `configmap.yaml`: Non-secret runtime configuration (`AWS_REGION`, `S3_BUCKET_NAME`, `S3_ENDPOINT`, `S3_PATH_STYLE_ACCESS`).
  - `secret-store.yaml` & `external-secret.yaml`: `ClusterSecretStore` (`aws-secrets-manager`) and `ExternalSecret` (`java-api-db-external-secret`) syncing `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD` into `java-api-db-secret`.
  - `deployment.yaml`: 2 replicas, non-root `securityContext`, CPU/memory `requests` (`100m` / `256Mi`) and `limits` (`500m` / `512Mi`), liveness/readiness probes, and `ndots: 2` DNS option.
  - `service.yaml`: `ClusterIP` Service mapping port `80` to container port `8080`.
  - `ingress.yaml`: ALB Ingress (`ingressClassName: alb`, `scheme: internet-facing`, `target-type: ip`, readiness health check path).
- **Local overlay (`k8s/overlays/local/`):** Adapts the Ingress for `k3d` Traefik, points `S3_ENDPOINT` to in-cluster Moto (`http://local-s3.eks-java-api.svc.cluster.local:5000`), injects dummy local S3 credentials, and switches `ClusterSecretStore` to the External Secrets `fake` provider.
- **Helm chart (`charts/java-api/`):** Parameterized chart covering the same workload, IRSA ServiceAccount, ExternalSecret, `ClusterIP` Service, and ALB Ingress resources (`charts/java-api/values.yaml`).

---

## Quick Start & Verification

### 1. Offline Verification (Maven, Terraform, Kustomize, Helm)

```bash
make verify
```

Or run individual checks:

```bash
make test          # Spring Boot unit & MockMvc tests
make docker-build  # Build project6-java-api:local
make tf-validate   # terraform fmt -check, init -backend=false, validate
make k8s-validate  # Kustomize render, YAML parse, helm lint, helm template
```

### 2. Local End-to-End Verification in `k3d`

Prerequisites: `docker`, `k3d`, `kubectl`, `helm`, `python3`, `curl`.

```bash
bash scripts/verify-local.sh
```

The script creates a temporary `k3d` cluster, imports `project6-java-api:local` and `motoserver/moto:5.0.16`, installs External Secrets Operator via Helm, deploys the local S3 mock, applies `k8s/overlays/local`, verifies `ExternalSecret` sync (`java-api-db-secret`), validates Ingress HTTP endpoints (`/actuator/health/readiness`, `/api/v1/db/status`, `/api/v1/s3/objects`), exercises `PUT`/`GET` S3 calls from inside the running Pod through the `ClusterIP` Service, and deletes the temporary cluster on exit.

### 3. Deploying to Amazon EKS

```bash
cp infra/terraform.tfvars.example infra/terraform.tfvars
terraform -chdir=infra init
terraform -chdir=infra apply

aws eks update-kubeconfig --region us-east-1 --name "$(terraform -chdir=infra output -raw cluster_name)"
```

Update the image repository, `eks.amazonaws.com/role-arn` (`terraform -chdir=infra output -raw java_api_irsa_role_arn`), and `S3_BUCKET_NAME` (`terraform -chdir=infra output -raw s3_bucket_name`), then deploy via Helm or Kustomize:

```bash
helm upgrade --install java-api charts/java-api \
  --namespace eks-java-api \
  --create-namespace \
  --set serviceAccount.roleArn="$(terraform -chdir=infra output -raw java_api_irsa_role_arn)" \
  --set config.s3BucketName="$(terraform -chdir=infra output -raw s3_bucket_name)"
```
