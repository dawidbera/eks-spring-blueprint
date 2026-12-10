SHELL := /bin/bash

BACKEND_DIR := backend
INFRA_DIR := infra
K8S_BASE_DIR := k8s/base
K8S_LOCAL_DIR := k8s/overlays/local
IMAGE_NAME ?= project6-java-api
IMAGE_TAG ?= local

.PHONY: help build test docker-build tf-fmt tf-init tf-validate k8s-validate verify-local verify clean

help:
	@echo "Available targets:"
	@echo "  build         Compile and package the Java Spring Boot API"
	@echo "  test          Run Maven unit and MockMvc tests"
	@echo "  docker-build  Build the multi-stage Docker image ($(IMAGE_NAME):$(IMAGE_TAG))"
	@echo "  tf-fmt        Check Terraform formatting"
	@echo "  tf-init       Initialize Terraform without remote backend"
	@echo "  tf-validate   Validate Terraform configuration"
	@echo "  k8s-validate  Validate Kubernetes manifests and Kustomize overlays"
	@echo "  verify-local  Run full end-to-end k3d verification"
	@echo "  verify        Run tests, Terraform validation, and K8s manifest validation"
	@echo "  clean         Remove build artifacts"

build:
	mvn -f $(BACKEND_DIR)/pom.xml -B package -DskipTests

test:
	mvn -f $(BACKEND_DIR)/pom.xml -B test

docker-build:
	docker build -t $(IMAGE_NAME):$(IMAGE_TAG) $(BACKEND_DIR)

tf-fmt:
	terraform -chdir=$(INFRA_DIR) fmt -check -recursive

tf-init:
	terraform -chdir=$(INFRA_DIR) init -backend=false

tf-validate: tf-fmt tf-init
	terraform -chdir=$(INFRA_DIR) validate

k8s-validate:
	kubectl kustomize $(K8S_BASE_DIR) > /dev/null
	kubectl kustomize $(K8S_LOCAL_DIR) > /dev/null
	python3 -c 'import subprocess, yaml; [list(yaml.safe_load_all(subprocess.check_output(["kubectl","kustomize",d]))) for d in ["$(K8S_BASE_DIR)","$(K8S_LOCAL_DIR)"]]'
	helm lint charts/java-api
	helm template java-api charts/java-api > /dev/null

verify-local:
	bash scripts/verify-local.sh

verify: test tf-validate k8s-validate

clean:
	mvn -f $(BACKEND_DIR)/pom.xml -B clean
