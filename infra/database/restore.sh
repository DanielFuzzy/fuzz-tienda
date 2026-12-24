#!/bin/sh
# Puts a saved file into an empty database. Refuses to touch one that already holds a collection.
#   DATABASE_URL=postgresql://user:password@host:port/database infra/database/restore.sh file
set -eu
: "${DATABASE_URL:?Set DATABASE_URL to an empty database}"
export DATABASE_URL
file=${1:?Name the file to restore}
run() {
  docker run --rm -i --network "${DOCKER_NETWORK:-bridge}" -e DATABASE_URL \
    "${POSTGRES_IMAGE:-postgres:17-alpine}" sh -c "$1"
}
found=$(run 'psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -Atc "select count(*) from pg_namespace where nspname = '"'collection'"'"' < /dev/null)
if [ "$found" != 0 ]; then
  echo "This database already holds a collection. Nothing was changed." >&2
  exit 1
fi
run 'exec pg_restore --exit-on-error --single-transaction --no-owner --no-acl --dbname "$DATABASE_URL"' < "$file"
echo "Restored $file"
