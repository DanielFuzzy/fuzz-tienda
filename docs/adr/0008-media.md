# 8. Media: direct uploads, libvips and the outbox

Status: accepted, 2026-12-24

## Context

Photos and recordings are too large to pass through the backend. Pictures need three WebP versions,
and phones deliver HEIC. Processing must survive a restart.

## Decision

**Upload.** The backend signs a PUT for one temporary key, one content type and one exact size. After
the upload it checks size and first bytes, then copies exactly the checked content (by ETag) to its
final key. The signed address stays valid for minutes, but it can no longer reach the file that
counts. A pending `MediaAsset` is the upload session; there is no separate aggregate.

**Pictures.** libvips 8.18 (LGPL-2.1) does the work, run as a separate program over standard streams.
It has real WebP encoding and HEIC decoding, corrects rotation, converts to sRGB and shrinks while
loading. A crash or hostile file ends that process, not the application, and untrusted decoders are
switched off. Java's own ImageIO writes no WebP and reads no HEIC. In-process bindings would share
memory with the application.

**Outbox.** `messaging.outbox` holds work, not a copy of every event. An entry is written in the
transaction that needs it. A worker in the same application claims entries with `skip locked` and a
lease, retries with growing pauses, and gives up after five attempts. Handlers may run twice.

**Privacy.** Optimized versions carry no metadata. Only the capture date goes to the database. The
original keeps everything, including a GPS position if the phone wrote one.

**Removal** hides a file and keeps it in the bucket, until a retention policy is approved.

**Local S3.** Versity S3 Gateway (Apache-2.0). MinIO's and LocalStack's repositories are archived.

## Consequences

The host needs libvips; development and tests use a container instead. A single PUT limits files to
50 MB per picture and 300 MB per recording, without resuming. Links expire after 15 minutes, and the
interface fetches new ones when a file fails to load.
