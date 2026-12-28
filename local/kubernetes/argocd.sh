#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
project_dir="$(cd "${script_dir}/../.." && pwd)"
source "${script_dir}/cluster.env"

for tool in helm kubectl minikube; do
    if ! command -v "${tool}" >/dev/null 2>&1; then
        printf 'Required tool is missing: %s\n' "${tool}" >&2
        exit 1
    fi
done

if ! kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus get \
    secret/janus-postgres secret/janus-redis secret/janus-tenant-issuer \
    secret/janus-credential-verification secret/janus-signing-keystore \
    secret/janus-signing-keys --output=name >/dev/null; then
    printf 'Start Janus with local/kubernetes/start.sh before enabling Argo CD.\n' >&2
    exit 1
fi

helm upgrade --install argocd argo-cd \
    --repo=https://argoproj.github.io/argo-helm \
    --version="${JANUS_ARGOCD_CHART_VERSION}" \
    --kube-context="${JANUS_CLUSTER_PROFILE}" \
    --namespace=argocd --create-namespace \
    --values="${script_dir}/values/argocd/values.yaml" \
    --wait --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

authorization_url="http://$(minikube ip --profile="${JANUS_CLUSTER_PROFILE}"):${JANUS_AUTHORIZATION_NODE_PORT}"

apply_application() {
    local name="$1"
    local node_port="$2"
    local patch="
spec:
  source:
    helm:
      valuesObject:
        service:
          nodePort: ${node_port}
"

    if [[ "${name}" == authorization-server ]]; then
        patch+="
        env:
          JANUS_ISSUER: ${authorization_url}
          JANUS_X5U_BASE_URL: ${authorization_url}/certs
"
    fi

    kubectl patch --local \
        --filename="${project_dir}/infra/kubernetes/argocd/${name}.yaml" \
        --type=merge --patch="${patch}" --output=yaml |
        kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=argocd apply --filename=-
}

apply_application tenancy-service "${JANUS_TENANCY_NODE_PORT}"
apply_application identity-service "${JANUS_IDENTITY_NODE_PORT}"
apply_application authorization-server "${JANUS_AUTHORIZATION_NODE_PORT}"
apply_application logging-service "${JANUS_LOGGING_NODE_PORT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=argocd wait applications \
    --selector=app.kubernetes.io/part-of=janus \
    --for=jsonpath='{.status.sync.status}'=Synced --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"
kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=argocd wait applications \
    --selector=app.kubernetes.io/part-of=janus \
    --for=jsonpath='{.status.health.status}'=Healthy --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

printf 'Argo CD now manages the four Janus services.\n'
printf 'Open the UI with: kubectl --context=%s --namespace=argocd port-forward service/argocd-server 8443:443\n' \
    "${JANUS_CLUSTER_PROFILE}"
printf 'Then visit https://localhost:8443 and sign in as admin.\n'
printf "Read the initial password with: kubectl --context=%s --namespace=argocd get secret argocd-initial-admin-secret --output=jsonpath='{.data.password}' | base64 --decode\n" \
    "${JANUS_CLUSTER_PROFILE}"
