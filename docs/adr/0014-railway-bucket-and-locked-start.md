# 14. Railway's bucket, and a start without a password

Status: accepted, 2026-12-25. Extends [ADR 0012](0012-deployment.md) and [ADR 0008](0008-media.md).

## Context

The owner wants Railway's agent to deploy the vault, and to enter the secrets afterwards. The application
refused to start without them, and it could store files only on AWS.

## Decision

**Any S3 service.** `CYMBAL_MEDIA_ENDPOINT` names one other than AWS. The addresses in the content security
policy follow from the same settings. On Railway its own bucket is used, so that no AWS account is needed.

**Locked instead of stopped.** Without a password hash the application starts, logs a warning and rejects
every sign-in. There is no default password, so a public address reveals nothing. Everything else that
is required still stops the start.

**A fixed heap of 512 MB.** Railway charges for memory in use and shows the container a far higher limit, of
which Java would have taken 60 percent.

## Consequences

Railway's buckets have no versioning, no backups and no key that is barred from deleting. The application
never deletes originals, but nothing protects them from a mistake in Railway's settings. Changing to AWS
later means copying the files and changing five variables; the database holds only their paths.

Railway installs PostgreSQL 18 by default. The end-to-end tests passed on it once; CI stays on 17.
