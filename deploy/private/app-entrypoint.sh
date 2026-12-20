#!/bin/sh
set -eu

load_secret() {
  variable="$1"
  file_variable="${variable}_FILE"
  eval "file_path=\${$file_variable:-}"
  if [ -z "$file_path" ] || [ ! -r "$file_path" ]; then
    echo "configuration error: required secret file for $variable is unavailable" >&2
    exit 10
  fi
  secret_value=$(tr -d '\r\n' < "$file_path")
  if [ -z "$secret_value" ]; then
    echo "configuration error: required secret file for $variable is empty" >&2
    exit 10
  fi
  export "$variable=$secret_value"
  unset secret_value file_path file_variable
}

load_secret HAOCHAT_DB_PASSWORD
load_secret HAOCHAT_REDIS_PASSWORD
load_secret HAOCHAT_METRICS_TOKEN
if [ -n "${HAOCHAT_DEVICE_CODE_WEBHOOK_URL:-}" ]; then
  load_secret HAOCHAT_DEVICE_CODE_WEBHOOK_TOKEN
fi
if [ -n "${HAOCHAT_PHONE_CODE_WEBHOOK_URL:-}" ] || [ -n "${HAOCHAT_EMAIL_CODE_WEBHOOK_URL:-}" ]; then
  load_secret HAOCHAT_VERIFICATION_WEBHOOK_TOKEN
fi
if [ "${HAOCHAT_BOOTSTRAP_ENABLED:-false}" = "true" ]; then
  load_secret HAOCHAT_BOOTSTRAP_TOKEN
fi
if [ "${HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED:-false}" = "true" ]; then
  load_secret HAOCHAT_OPEN_PLATFORM_SIGNING_MASTER_KEY
fi
if [ "${HAOCHAT_RTC_ENABLED:-false}" = "true" ]; then
  load_secret HAOCHAT_RTC_TURN_SHARED_SECRET
fi
if [ "${HAOCHAT_DOCUMENT_OFFICE_ADAPTER:-disabled}" != "disabled" ]; then
  load_secret HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET
fi

java -Dloader.main=com.haochat.system.operations.infrastructure.ConfigurationDoctor \
  -cp /app/haochat.jar org.springframework.boot.loader.launch.PropertiesLauncher

exec java ${JAVA_TOOL_OPTIONS:-} -jar /app/haochat.jar
