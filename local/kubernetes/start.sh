#!/usr/bin/env bash
set -euo pipefail

# Find the repository and shared charts, then load the local cluster settings.
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
project_dir="$(cd "${script_dir}/../.." && pwd)"
kubernetes_dir="${project_dir}/infra/kubernetes"
source "${script_dir}/cluster.env"

check_requirements() {
    local tool

    # Check that the tools needed to create and deploy the cluster are installed.
    for tool in docker minikube kubectl helm; do
        if ! command -v "${tool}" >/dev/null 2>&1; then
            printf 'Required tool is missing: %s\n' "${tool}" >&2
            exit 1
        fi
    done

    # Require the passwords and service tokens before creating any cluster resources.
    : "${JANUS_REDIS_PASSWORD:?JANUS_REDIS_PASSWORD must be set}"
    : "${JANUS_POSTGRES_PASSWORD:?JANUS_POSTGRES_PASSWORD must be set}"
    : "${JANUS_TENANT_ISSUER_SERVICE_TOKEN:?JANUS_TENANT_ISSUER_SERVICE_TOKEN must be set}"
    : "${JANUS_ORGANIZATION_ONBOARDING_SERVICE_TOKEN:?JANUS_ORGANIZATION_ONBOARDING_SERVICE_TOKEN must be set}"
    : "${JANUS_CREDENTIAL_VERIFICATION_SERVICE_TOKEN:?JANUS_CREDENTIAL_VERIFICATION_SERVICE_TOKEN must be set}"
    : "${JANUS_SIGNING_KEYSTORE_PASSWORD:?JANUS_SIGNING_KEYSTORE_PASSWORD must be set}"

    # Minikube runs its nodes in Docker, so the daemon must be accessible.
    if ! docker info >/dev/null 2>&1; then
        printf 'Docker must be running and accessible to the current user.\n' >&2
        exit 1
    fi
}

start_cluster() {
    # Start the Janus cluster without changing the current kubectl context.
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

    # Wait for the nodes, then create the namespaces used by Janus and Strimzi.
    kubectl --context="${JANUS_CLUSTER_PROFILE}" wait nodes \
        --all --for=condition=Ready --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    kubectl --context="${JANUS_CLUSTER_PROFILE}" apply \
        --filename="${kubernetes_dir}/namespaces.yaml"
}

apply_secret() {
    local name="$1"
    local key="$2"
    local value="$3"

    # Send the value through stdin so it is not exposed in command arguments.
    printf '%s' "${value}" |
        kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
            create secret generic "${name}" \
            --from-file="${key}=/dev/stdin" --dry-run=client --output=yaml |
        kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus apply --filename=-
}

deploy_postgres() {
    local postgres_password_data
    local stored_postgres_password_data

    # PostgreSQL keeps its password in the data volume. Changing only the Secret
    # would leave it out of sync with the database, so reject a different password.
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

    # Store the verified password before installing PostgreSQL.
    apply_secret janus-postgres password "${JANUS_POSTGRES_PASSWORD}"

    # Install or update PostgreSQL and wait until it is ready.
    helm upgrade --install janus-postgres "${kubernetes_dir}/postgres" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" \
        --namespace=janus \
        --values="${script_dir}/values/infrastructure/postgres.yaml" \
        --wait \
        --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get configmap/janus-postgres-init --output=jsonpath='{.data.init-databases\.sql}' |
        kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
            exec -i statefulset/janus-postgres -- \
            psql --username=postgres --dbname=postgres --set=ON_ERROR_STOP=1
}

deploy_apicurio() {
    local cluster_ip

    # The UI calls the API from the browser, so both URLs must use Minikube's address.
    cluster_ip="$(minikube ip --profile="${JANUS_CLUSTER_PROFILE}")"

    helm upgrade --install janus-apicurio "${kubernetes_dir}/apicurio" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" \
        --namespace=janus \
        --values="${script_dir}/values/infrastructure/apicurio.yaml" \
        --set "registry.service.nodePort=${JANUS_REGISTRY_NODE_PORT}" \
        --set "ui.service.nodePort=${JANUS_REGISTRY_UI_NODE_PORT}" \
        --set-string "registry.publicUrl=http://${cluster_ip}:${JANUS_REGISTRY_NODE_PORT}" \
        --set-string "ui.publicUrl=http://${cluster_ip}:${JANUS_REGISTRY_UI_NODE_PORT}" \
        --wait \
        --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"
}

deploy_redis() {
    local redis_secret_version

    # Create or update the password Secret before deploying Redis.
    apply_secret janus-redis password "${JANUS_REDIS_PASSWORD}"

    # Put the Secret version in the pod template so a password change restarts Redis.
    redis_secret_version="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get secret/janus-redis --output=jsonpath='{.metadata.resourceVersion}')"

    helm upgrade --install janus-redis "${kubernetes_dir}/redis" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" \
        --namespace=janus \
        --values="${script_dir}/values/infrastructure/redis.yaml" \
        --set-string "auth.secretVersion=${redis_secret_version}" \
        --wait \
        --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"
}

deploy_kafka() {
    # Install Strimzi first; it manages the Kafka cluster defined by our chart.
    helm upgrade --install strimzi oci://quay.io/strimzi-helm/strimzi-kafka-operator \
        --version="${JANUS_STRIMZI_CHART_VERSION}" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" \
        --namespace=strimzi \
        --values="${script_dir}/values/infrastructure/strimzi.yaml" \
        --wait \
        --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    # Wait until Kubernetes recognizes the resource types used by the Kafka chart.
    kubectl --context="${JANUS_CLUSTER_PROFILE}" wait \
        crd/kafkas.kafka.strimzi.io crd/kafkanodepools.kafka.strimzi.io \
        --for=condition=Established --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    # Apply the Kafka cluster and topic configuration through Helm.
    helm upgrade --install janus-kafka "${kubernetes_dir}/kafka" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" \
        --namespace=janus \
        --values="${script_dir}/values/infrastructure/kafka.yaml" \
        --wait \
        --timeout="${JANUS_KAFKA_READY_TIMEOUT}"

    # Wait for Strimzi to finish starting Kafka and creating its topics.
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus wait kafka/janus-kafka \
        --for=condition=Ready --timeout="${JANUS_KAFKA_READY_TIMEOUT}"

    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus wait kafkatopics \
        --selector=strimzi.io/cluster=janus-kafka \
        --for=condition=Ready --timeout="${JANUS_KAFKA_READY_TIMEOUT}"
}

create_service_secrets() {
    local keystore_password_data
    local stored_keystore_password_data

    # The signing keystore survives restarts. Its Secret must keep the password
    # that opens the existing file until the keystore itself has been rekeyed.
    keystore_password_data="$(printf '%s' "${JANUS_SIGNING_KEYSTORE_PASSWORD}" |
        kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
            create secret generic janus-signing-keystore \
            --from-file=password=/dev/stdin --dry-run=client --output=jsonpath='{.data.password}')"
    stored_keystore_password_data="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get secret/janus-signing-keystore --ignore-not-found --output=jsonpath='{.data.password}')"

    if [[ -n "${stored_keystore_password_data}" && \
        "${stored_keystore_password_data}" != "${keystore_password_data}" ]]; then
        printf 'JANUS_SIGNING_KEYSTORE_PASSWORD differs from the existing keystore Secret.\n' >&2
        printf 'Change the persisted keystore password and update its Secret before changing this value.\n' >&2
        exit 1
    fi

    # Give the services the credentials they already use for internal calls and signing.
    apply_secret janus-tenant-issuer token "${JANUS_TENANT_ISSUER_SERVICE_TOKEN}"
    apply_secret janus-organization-onboarding token "${JANUS_ORGANIZATION_ONBOARDING_SERVICE_TOKEN}"
    apply_secret janus-credential-verification token "${JANUS_CREDENTIAL_VERIFICATION_SERVICE_TOKEN}"
    apply_secret janus-signing-keystore password "${JANUS_SIGNING_KEYSTORE_PASSWORD}"
}

provision_signing_keys() (
    local image="$1"
    local existing_secret
    local existing_volume
    local temporary_directory

    # Keep an existing keystore Secret; replacing it would invalidate issued tokens.
    existing_secret="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get secret/janus-signing-keys --ignore-not-found --output=name)"
    if [[ -n "${existing_secret}" ]]; then
        return
    fi

    # Keep the exported keystore private and remove it when this step finishes.
    umask 077
    temporary_directory="$(mktemp -d)"
    trap 'rm -rf -- "${temporary_directory}"' EXIT

    # Migrate the old volume before changing the deployment to a read-only Secret.
    existing_volume="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get pvc/authorization-server-signing-keys --ignore-not-found --output=name)"
    if [[ -n "${existing_volume}" ]]; then
        if ! kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
            exec deployment/authorization-server -- cat /var/lib/janus/signing.p12 \
            > "${temporary_directory}/signing.p12"; then
            printf 'Could not read the existing signing keystore. Restore the old authorization pod before retrying.\n' >&2
            exit 1
        fi
    fi

    # The same image validates imported keys or creates them for a fresh installation.
    export JANUS_SIGNING_KEYSTORE_PASSWORD
    docker run --rm \
        --user="$(id -u):$(id -g)" \
        --env JANUS_SIGNING_KEYSTORE_PASSWORD \
        --env JANUS_SIGNING_KEYSTORE_PATH=/var/lib/janus/signing.p12 \
        --mount="type=bind,source=${temporary_directory},target=/var/lib/janus" \
        "${image}" --provision-signing-keys

    # Create rather than update, so another run cannot overwrite the installed keys.
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        create secret generic janus-signing-keys \
        --from-file="signing.p12=${temporary_directory}/signing.p12"
)

deploy_services() {
    local chart_dir="${kubernetes_dir}/services"
    local image_tag
    local service
    local public_url
    local argocd_crd
    local managed_applications

    argocd_crd="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" \
        get crd/applications.argoproj.io --ignore-not-found --output=name)"
    if [[ -n "${argocd_crd}" ]]; then
        managed_applications="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=argocd \
            get applications --selector=app.kubernetes.io/part-of=janus --output=name)"
        if [[ -n "${managed_applications}" ]]; then
            printf 'Argo CD manages Janus services; skipping local builds and Helm service deployments.\n'
            return
        fi
    fi

    # Give each run a new image tag so changed application code replaces the old pods.
    image_tag="local-$(date +%s)"
    for service in tenancy-service identity-service authorization-server logging-service; do
        docker build \
            --file="${project_dir}/services/${service}/Dockerfile" \
            --tag="janus/${service}:${image_tag}" \
            "${project_dir}"
        minikube image load --profile="${JANUS_CLUSTER_PROFILE}" --daemon=true \
            "janus/${service}:${image_tag}"
    done

    provision_signing_keys "janus/authorization-server:${image_tag}"

    # Use Minikube's address for browser-facing issuer and certificate URLs.
    public_url="http://$(minikube ip --profile="${JANUS_CLUSTER_PROFILE}"):${JANUS_AUTHORIZATION_NODE_PORT}"

    # Reuse the chart, with shared settings followed by each service's own settings.
    helm upgrade --install tenancy-service "${chart_dir}" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        --values="${script_dir}/values/services/shared.yaml" \
        --values="${script_dir}/values/services/tenancy.yaml" \
        --set-string "imageTag=${image_tag}" \
        --set "service.nodePort=${JANUS_TENANCY_NODE_PORT}" \
        --wait --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    helm upgrade --install identity-service "${chart_dir}" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        --values="${script_dir}/values/services/shared.yaml" \
        --values="${script_dir}/values/services/identity.yaml" \
        --set-string "imageTag=${image_tag}" \
        --set "service.nodePort=${JANUS_IDENTITY_NODE_PORT}" \
        --wait --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    helm upgrade --install authorization-server "${chart_dir}" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        --values="${script_dir}/values/services/shared.yaml" \
        --values="${script_dir}/values/services/authorization.yaml" \
        --set-string "imageTag=${image_tag}" \
        --set "service.nodePort=${JANUS_AUTHORIZATION_NODE_PORT}" \
        --set-string "env.JANUS_ISSUER=${public_url}" \
        --set-string "env.JANUS_X5U_BASE_URL=${public_url}/certs" \
        --wait --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"

    helm upgrade --install logging-service "${chart_dir}" \
        --kube-context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        --values="${script_dir}/values/services/shared.yaml" \
        --values="${script_dir}/values/services/logging.yaml" \
        --set-string "imageTag=${image_tag}" \
        --set "service.nodePort=${JANUS_LOGGING_NODE_PORT}" \
        --wait --timeout="${JANUS_BOOTSTRAP_TIMEOUT}"
}

show_connections() {
    local cluster_ip
    local redis_port
    local postgres_port

    # Show the cluster's nodes, pods and Kafka listener addresses.
    kubectl --context="${JANUS_CLUSTER_PROFILE}" get nodes
    kubectl --context="${JANUS_CLUSTER_PROFILE}" get pods --namespace=strimzi
    kubectl --context="${JANUS_CLUSTER_PROFILE}" get pods --namespace=janus
    kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus get kafka/janus-kafka \
        --output='jsonpath={range .status.listeners[*]}{.name}{": "}{.bootstrapServers}{"\n"}{end}'

    # Read the cluster IP and service ports to show the local connection addresses.
    cluster_ip="$(minikube ip --profile="${JANUS_CLUSTER_PROFILE}")"
    redis_port="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get service/janus-redis --output=jsonpath='{.spec.ports[0].nodePort}')"
    postgres_port="$(kubectl --context="${JANUS_CLUSTER_PROFILE}" --namespace=janus \
        get service/janus-postgres --output=jsonpath='{.spec.ports[0].nodePort}')"
    printf 'Redis internal: janus-redis.janus.svc:6379\nRedis local: %s:%s\n' \
        "${cluster_ip}" "${redis_port}"
    printf 'PostgreSQL internal: janus-postgres.janus.svc:5432\nPostgreSQL local: %s:%s\n' \
        "${cluster_ip}" "${postgres_port}"
    printf 'Authorization: http://%s:%s\n' "${cluster_ip}" "${JANUS_AUTHORIZATION_NODE_PORT}"
    printf 'Identity: http://%s:%s\n' "${cluster_ip}" "${JANUS_IDENTITY_NODE_PORT}"
    printf 'Tenancy: http://%s:%s\n' "${cluster_ip}" "${JANUS_TENANCY_NODE_PORT}"
    printf 'Logging: http://%s:%s\n' "${cluster_ip}" "${JANUS_LOGGING_NODE_PORT}"
    printf 'Schema Registry: http://%s:%s/apis/registry/v3\n' \
        "${cluster_ip}" "${JANUS_REGISTRY_NODE_PORT}"
    printf 'Schema Registry UI: http://%s:%s\n' "${cluster_ip}" "${JANUS_REGISTRY_UI_NODE_PORT}"
}

# Set up the cluster and its services in order, then show how to connect.
check_requirements
start_cluster
deploy_postgres
deploy_apicurio
deploy_redis
deploy_kafka
create_service_secrets
deploy_services
show_connections
