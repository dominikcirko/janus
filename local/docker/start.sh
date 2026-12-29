#!/usr/bin/env bash
set -euo pipefail

readonly CREDENTIALS_FILE=".env"
readonly SECRET_LENGTH_BYTES=32

create_credentials_if_missing() {
    local credential_names=(
        JANUS_POSTGRES_PASSWORD
        JANUS_REDIS_PASSWORD
        JANUS_TENANT_ISSUER_SERVICE_TOKEN
        JANUS_ORGANIZATION_ONBOARDING_SERVICE_TOKEN
        JANUS_CREDENTIAL_VERIFICATION_SERVICE_TOKEN
        JANUS_SIGNING_KEYSTORE_PASSWORD
    )
    local credentials=()
    local name
    local secret

    for name in "${credential_names[@]}"; do
        if [[ -e "$CREDENTIALS_FILE" ]] && grep -q "^${name}=" "$CREDENTIALS_FILE"; then
            continue
        fi
        secret="$(openssl rand -hex "$SECRET_LENGTH_BYTES")"
        credentials+=("$name=$secret")
    done

    if [[ ${#credentials[@]} -eq 0 ]]; then
        return
    fi

    (
        umask 077
        printf '\n%s\n' "${credentials[@]}" >> "$CREDENTIALS_FILE"
    )
}

script_directory="$(dirname "$0")"
cd "$script_directory"

create_credentials_if_missing

printf '%s\n' \
    'Frontend: http://localhost:4200' \
    'Authorization: http://localhost:8080' \
    'Identity: http://localhost:8081' \
    'Tenancy: http://localhost:8082' \
    'Logging: http://localhost:8084' \
    'Schema Registry: http://localhost:8083/apis/registry/v3' \
    'Schema Registry UI: http://localhost:8888'

exec docker compose \
    --env-file "$CREDENTIALS_FILE" \
    --file compose.yaml \
    up --build "$@"
