#!/bin/sh
# Proves that a saved file can be restored: into a throwaway database, whose row counts it prints.
#   infra/database/restore-test.sh file
set -eu
file=${1:?Name the file to test}
name=cymbal-vault-restore-test-$$
network=$name
cleanup() {
  docker rm -f -v "$name" > /dev/null 2>&1 || true
  docker network rm "$network" > /dev/null 2>&1 || true
}
trap cleanup EXIT
docker network create "$network" > /dev/null
docker run -d --name "$name" --network "$network" -e POSTGRES_PASSWORD=throwaway \
  "${POSTGRES_IMAGE:-postgres:17-alpine}" > /dev/null
tries=0
# Over TCP, because the server that only prepares the database doesn't listen there.
until docker exec "$name" pg_isready -q -h 127.0.0.1 -U postgres; do
  tries=$((tries + 1))
  [ "$tries" -lt 60 ] || { echo "The throwaway database didn't start" >&2; exit 1; }
  sleep 1
done
DATABASE_URL="postgresql://postgres:throwaway@$name:5432/postgres" DOCKER_NETWORK=$network \
  "$(dirname "$0")/restore.sh" "$file"
docker exec -i "$name" psql -U postgres -v ON_ERROR_STOP=1 -At -F ' ' < "$(dirname "$0")/row-counts.sql"
