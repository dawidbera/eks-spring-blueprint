#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
CLUSTER_NAME="${K3D_CLUSTER_NAME:-project6-verify}"
NAMESPACE="eks-java-api"
IMAGE_NAME="${IMAGE_NAME:-project6-java-api:local}"
MOTO_IMAGE="${MOTO_IMAGE:-motoserver/moto:5.0.16}"
TMP_KUBECONFIG="$(mktemp -t project6-kubeconfig.XXXXXX)"

cleanup() {
  local exit_code=$?
  echo "[verify-local] Cleaning up temporary k3d cluster '${CLUSTER_NAME}'..."
  k3d cluster delete "${CLUSTER_NAME}" >/dev/null 2>&1 || true
  rm -f "${TMP_KUBECONFIG}"
  exit "${exit_code}"
}
trap cleanup EXIT

find_free_port() {
  python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1]); s.close()'
}

HTTP_PORT="${LOCAL_INGRESS_PORT:-$(find_free_port)}"

for tool in docker k3d kubectl helm python3 curl; do
  command -v "${tool}" >/dev/null 2>&1 || {
    echo "Missing required tool: ${tool}" >&2
    exit 1
  }
done

if ! docker image inspect "${IMAGE_NAME}" >/dev/null 2>&1 || [[ "${REBUILD:-0}" == "1" ]]; then
  echo "[verify-local] Building Docker image ${IMAGE_NAME}..."
  docker build -t "${IMAGE_NAME}" "${PROJECT_DIR}/backend"
fi

if ! docker image inspect "${MOTO_IMAGE}" >/dev/null 2>&1; then
  echo "[verify-local] Pulling S3 mock image ${MOTO_IMAGE}..."
  docker pull "${MOTO_IMAGE}"
fi

echo "[verify-local] Creating temporary k3d cluster '${CLUSTER_NAME}' (Ingress port ${HTTP_PORT})..."
k3d cluster delete "${CLUSTER_NAME}" >/dev/null 2>&1 || true
k3d cluster create "${CLUSTER_NAME}" \
  --wait \
  --kubeconfig-switch-context=false \
  -p "${HTTP_PORT}:80@loadbalancer"

k3d kubeconfig get "${CLUSTER_NAME}" > "${TMP_KUBECONFIG}"
export KUBECONFIG="${TMP_KUBECONFIG}"

echo "[verify-local] Waiting for CoreDNS and Traefik in kube-system..."
kubectl -n kube-system rollout status deployment/coredns --timeout=120s
if kubectl -n kube-system get deployment/traefik >/dev/null 2>&1; then
  kubectl -n kube-system rollout status deployment/traefik --timeout=120s
fi

echo "[verify-local] Importing container images into k3d..."
k3d image import "${IMAGE_NAME}" "${MOTO_IMAGE}" -c "${CLUSTER_NAME}"

echo "[verify-local] Installing External Secrets Operator via Helm..."
helm repo add external-secrets https://charts.external-secrets.io --force-update >/dev/null
helm upgrade --install external-secrets external-secrets/external-secrets \
  --version 0.14.3 \
  --namespace external-secrets \
  --create-namespace \
  --set installCRDs=true \
  --wait \
  --timeout 180s

echo "[verify-local] Deploying local S3 mock (Moto) and credentials secret..."
kubectl create namespace "${NAMESPACE}" --dry-run=client -o yaml | kubectl apply -f -
kubectl -n "${NAMESPACE}" create secret generic local-s3-credentials \
  --from-literal=AWS_ACCESS_KEY_ID=test \
  --from-literal=AWS_SECRET_ACCESS_KEY=test \
  --dry-run=client -o yaml | kubectl apply -f -

cat <<'EOF' | kubectl apply -f -
apiVersion: apps/v1
kind: Deployment
metadata:
  name: local-s3
  namespace: eks-java-api
spec:
  replicas: 1
  selector:
    matchLabels:
      app: local-s3
  template:
    metadata:
      labels:
        app: local-s3
    spec:
      containers:
        - name: moto
          image: motoserver/moto:5.0.16
          imagePullPolicy: IfNotPresent
          ports:
            - containerPort: 5000
          readinessProbe:
            tcpSocket:
              port: 5000
            initialDelaySeconds: 2
            periodSeconds: 3
---
apiVersion: v1
kind: Service
metadata:
  name: local-s3
  namespace: eks-java-api
spec:
  type: ClusterIP
  selector:
    app: local-s3
  ports:
    - name: http
      port: 5000
      targetPort: 5000
EOF

kubectl -n "${NAMESPACE}" rollout status deployment/local-s3 --timeout=120s

echo "[verify-local] Applying Kustomize overlay k8s/overlays/local..."
kubectl apply -k "${PROJECT_DIR}/k8s/overlays/local"

echo "[verify-local] Waiting for ExternalSecret synchronization..."
for _ in $(seq 1 30); do
  if kubectl -n "${NAMESPACE}" get secret java-api-db-secret >/dev/null 2>&1; then
    break
  fi
  sleep 2
done
kubectl -n "${NAMESPACE}" wait --for=condition=Ready externalsecret/java-api-db-external-secret --timeout=90s
DB_HOST_VAL="$(kubectl -n "${NAMESPACE}" get secret java-api-db-secret -o jsonpath='{.data.DB_HOST}' | base64 -d)"
echo "[verify-local] Verified ExternalSecret synced DB_HOST=${DB_HOST_VAL}"

echo "[verify-local] Waiting for java-api Deployment rollout..."
kubectl -n "${NAMESPACE}" rollout status deployment/java-api --timeout=180s

echo "[verify-local] Creating target S3 bucket 'project6-eks-data' inside local S3 mock..."
for attempt in $(seq 1 15); do
  if kubectl -n "${NAMESPACE}" exec deploy/java-api -- curl -sSf -X PUT "http://local-s3.eks-java-api.svc.cluster.local:5000/project6-eks-data" >/dev/null; then
    break
  fi
  if [[ "${attempt}" -eq 15 ]]; then
    echo "Failed to create S3 bucket in local-s3" >&2
    kubectl -n kube-system get pods -o wide >&2 || true
    exit 1
  fi
  sleep 2
done

echo "[verify-local] Verifying Ingress HTTP endpoints on 127.0.0.1:${HTTP_PORT}..."
for attempt in $(seq 1 20); do
  if curl -sf "http://127.0.0.1:${HTTP_PORT}/actuator/health/readiness" | grep -q '"UP"'; then
    break
  fi
  if [[ "${attempt}" -eq 20 ]]; then
    echo "Ingress readiness endpoint did not become healthy" >&2
    exit 1
  fi
  sleep 2
done

INGRESS_DB="$(curl -sf "http://127.0.0.1:${HTTP_PORT}/api/v1/db/status")"
echo "[verify-local] Ingress /api/v1/db/status: ${INGRESS_DB}"
echo "${INGRESS_DB}" | grep -q '"status":"CONFIGURED"'
if echo "${INGRESS_DB}" | grep -q "local-k3d-db-password"; then
  echo "ERROR: DB password leaked in /api/v1/db/status response!" >&2
  exit 1
fi

echo "[verify-local] Verifying ClusterIP Service & S3 read/write from inside the Pod..."
kubectl -n "${NAMESPACE}" exec deploy/java-api -- curl -sSf "http://java-api.eks-java-api.svc.cluster.local/api/v1/s3/health" | grep -q '"UP"'
kubectl -n "${NAMESPACE}" exec deploy/java-api -- curl -sSf -X PUT -H "Content-Type: text/plain" -d "hello-from-eks-pod" "http://java-api.eks-java-api.svc.cluster.local/api/v1/s3/objects/k3d-e2e.txt" | grep -q '"k3d-e2e.txt"'
POD_S3_GET="$(kubectl -n "${NAMESPACE}" exec deploy/java-api -- curl -sSf "http://java-api.eks-java-api.svc.cluster.local/api/v1/s3/objects/k3d-e2e.txt")"
echo "[verify-local] In-pod S3 GET response: ${POD_S3_GET}"
echo "${POD_S3_GET}" | grep -q "hello-from-eks-pod"

INGRESS_S3_LIST="$(curl -sf "http://127.0.0.1:${HTTP_PORT}/api/v1/s3/objects")"
echo "[verify-local] Ingress /api/v1/s3/objects: ${INGRESS_S3_LIST}"
echo "${INGRESS_S3_LIST}" | grep -q "k3d-e2e.txt"

echo "[verify-local] SUCCESS: k3d cluster, External Secrets sync, ClusterIP Service, Ingress, and Pod-to-S3 checks all passed."
