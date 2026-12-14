#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
source "${script_dir}/cluster.env"

for tool in docker minikube kubectl helm; do
    if ! command -v "${tool}" >/dev/null 2>&1; then
        printf 'Required tool is missing: %s\n' "${tool}" >&2
        exit 1
    fi
done

: "${JANUS_REDIS_PASSWORD:?JANUS_REDIS_PASSWORD must be set}"
: "${JANUS_POSTGRES_PASSWORD:?JANUS_POSTGRES_PASSWORD must be set}"

if ! docker info >/dev/null 2>&1; then
    printf 'Docker must be running and accessible to the current user.\n' >&2
    exit 1
fi

minikube start \
    --profile="${JANUS_CLUSTER_PROFILE}" \
    --driver=docker \
    --kubernetes-version="${JANUS_KUBERNETES_VERSION}" \
    --cpus="${JANUS_CLUSTER_CPUS}" \
    --memory="${JANUS_CLUSTER_MEMORY_MB}" \
    --nodes="${JANUS_CLUSTER_NODES}" \
    --keep-context \
    --wait=apiserver,system_pods \
    --wait-timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" wait nodes \
    --all --for=condition=Ready --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" apply \
    --filename="${script_dir}/../namespaces.yaml"

postgres_password_data="$(printf '%s' "${JANUS_POSTGRES_PASSWORD}" |
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        create secret generic janus-postgres \
        --from-file=password=/dev/stdin --dry-run=client --output=jsonpath='{.data.password}')"
stored_postgres_password_data="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
    get secret/janus-postgres --ignore-not-found --output=jsonpath='{.data.password}')"

if [[ -n "${stored_postgres_password_data}" && \
    "${stored_postgres_password_data}" != "${postgres_password_data}" ]]; then
    printf 'JANUS_POSTGRES_PASSWORD differs from the existing PostgreSQL Secret.\n' >&2
    printf 'Rotate the database password and update its Secret before changing this value.\n' >&2
    exit 1
fi

printf '%s' "${JANUS_POSTGRES_PASSWORD}" |
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        create secret generic janus-postgres \
        --from-file=password=/dev/stdin --dry-run=client --output=yaml |
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus apply --filename=-

helm upgrade --install janus-postgres "${script_dir}/../postgres" \
    --kube-context="${JANUS_CLUSTER_PROFILE}" \
    --namespace=janus \
    --values="${script_dir}/../postgres/values-local.yaml" \
    --wait \
    --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

printf '%s' "${JANUS_REDIS_PASSWORD}" |
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        create secret generic janus-redis \
        --from-file=password=/dev/stdin --dry-run=client --output=yaml |
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus apply --filename=-

redis_secret_version="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
    get secret/janus-redis --output=jsonpath='{.metadata.resourceVersion}')"

helm upgrade --install janus-redis "${script_dir}/../redis" \
    --kube-context="${JANUS_CLUSTER_PROFILE}" \
    --namespace=janus \
    --values="${script_dir}/../redis/values-local.yaml" \
    --set-string "auth.secretVersion=${redis_secret_version}" \
    --wait \
    --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

helm upgrade --install strimzi oci://quay.io/strimzi-helm/strimzi-kafka-operator \
    --version="${JANUS_STRIMZI_CHART_VERSION}" \
    --kube-context="${JANUS_CLUSTER_PROFILE}" \
    --namespace=strimzi \
    --values="${script_dir}/../strimzi/values-local.yaml" \
    --wait \
    --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" wait \
    crd/kafkas.kafka.strimzi.io crd/kafkanodepools.kafka.strimzi.io \
    --for=condition=Established --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

helm upgrade --install janus-kafka "${script_dir}/../kafka" \
    --kube-context="${JANUS_CLUSTER_PROFILE}" \
    --namespace=janus \
    --values="${script_dir}/../kafka/values-local.yaml" \
    --wait \
    --timeout="${JANUS_KAFKA_READY_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus wait kafka/janus-kafka \
    --for=condition=Ready --timeout="${JANUS_KAFKA_READY_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus wait kafkatopics \
    --selector=strimzi.io/cluster=janus-kafka \
    --for=condition=Ready --timeout="${JANUS_KAFKA_READY_TIMEOUT}"

kubectl --context="${JANUS_CLUSTER_PROFILE}" get nodes
kubectl --context="${JANUS_CLUSTER_PROFILE}" get pods --namespace=strimzi
kubectl --context="${JANUS_CLUSTER_PROFILE}" get pods --namespace=janus
kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus get kafka/janus-kafka \
    --output='jsonpath={range .status.listeners[*]}{.name}{": "}{.bootstrapServers}{"\n"}{end}'
cluster_ip="$(minikube ip --profile="${JANUS_CLUSTER_PROFILE}")"
redis_port="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
    get service/janus-redis --output=jsonpath='{.spec.ports[0].nodePort}')"
postgres_port="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
    get service/janus-postgres --output=jsonpath='{.spec.ports[0].nodePort}')"
printf 'Redis internal: janus-redis.janus.svc:6379\nRedis local: %s:%s\n' \
    "${cluster_ip}" "${redis_port}"
printf 'PostgreSQL internal: janus-postgres.janus.svc:5432\nPostgreSQL local: %s:%s\n' \
    "${cluster_ip}" "${postgres_port}"
