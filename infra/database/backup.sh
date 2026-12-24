#!/bin/sh
# Saves the database to a file. Needs only Docker.
#   DATABASE_URL=postgresql://user:password@host:port/database infra/database/backup.sh [file]
# The file holds the whole collection with prices and notes. Keep it private.
set -eu
: "${DATABASE_URL:?Set DATABASE_URL to the database to save}"
export DATABASE_URL
file=${1:-backups/cymbal-vault-$(date -u +%Y%m%dT%H%M%SZ).dump}
umask 077
mkdir -p "$(dirname "$file")"
trap 'rm -f "$file.partial"' EXIT
# Sessions stay out, so that nobody is signed in by a restored copy.
docker run --rm --network "${DOCKER_NETWORK:-bridge}" -e DATABASE_URL \
  "${POSTGRES_IMAGE:-postgres:17-alpine}" \
  sh -c 'exec pg_dump --format=custom --no-owner --no-acl --exclude-table-data="access.*" "$DATABASE_URL"' \
  > "$file.partial"
mv "$file.partial" "$file"
echo "Saved $file"
