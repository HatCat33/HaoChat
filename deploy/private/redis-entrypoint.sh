#!/bin/sh
set -eu
secret_file="${REDIS_PASSWORD_FILE:-/run/secrets/redis_password}"
if [ ! -r "$secret_file" ]; then
  echo "redis secret file unavailable" >&2
  exit 10
fi
password=$(tr -d '\r\n' < "$secret_file")
if [ "${#password}" -lt 16 ]; then
  echo "redis secret is too short" >&2
  exit 10
fi
umask 077
config=/run/haochat-redis/redis.conf
mkdir -p /run/haochat-redis
{
  echo 'bind 0.0.0.0'
  echo 'protected-mode yes'
  echo 'appendonly yes'
  echo 'appendfsync everysec'
  printf 'requirepass %s\n' "$password"
} > "$config"
unset password
exec /usr/local/bin/docker-entrypoint.sh redis-server "$config"
