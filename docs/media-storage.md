# Media storage

Photos and recordings live in one private S3 bucket per environment. The database holds only facts
about them.

```
temporary/{mediaId}/upload                            written by the browser, checked, then copied
cymbals/{cymbalId}/images/{mediaId}/original.{ext}    never changed or deleted
cymbals/{cymbalId}/images/{mediaId}/thumbnail.webp    up to 400 px, quality 75
cymbals/{cymbalId}/images/{mediaId}/standard.webp     up to 1600 px, quality 82
cymbals/{cymbalId}/images/{mediaId}/detail.webp       up to 2560 px, quality 90
cymbals/{cymbalId}/images/{mediaId}/studio/{id}/…     mask, preview, every finished picture and those of photoshoots; for hi-hats together also which pixels belong to which
cymbals/studio/{id}.png                               backgrounds and logo for studio pictures
cymbals/{cymbalId}/audio/{mediaId}/original.{ext}     never changed or deleted
cymbals/{cymbalId}/audio/{mediaId}/studio/{id}/…       the prepared MP3 files, one for each version
acquisitions/{acquisitionId}/evidence/{mediaId}/…     receipts and screenshots, same file names
intake/{draftId}/{mediaId}/…                          uploaded before the cymbal was registered
```

## Local development

`docker compose up` starts [Versity S3 Gateway](https://github.com/versity/versitygw) as a stand-in
for S3, and a container with libvips and FFmpeg. Nothing here needs an AWS account. After an update that changes
`backend/imaging`, run `docker compose build imaging` once.

## On Railway

A bucket from Railway needs no AWS account, see [Deployment](deployment.md). It speaks S3 at the address in
`CYMBAL_MEDIA_ENDPOINT`. It keeps no old versions, and its key could delete originals, which the application
never does.

## Setting up AWS

**These steps have not been run against AWS yet.** The application is tested only against the
stand-in, so upload one photo and one recording after setting up.

Replace `BUCKET` here and in `infra/s3/iam-policy.json`, and the origin in `infra/s3/cors.json`.

```sh
aws s3api create-bucket --bucket BUCKET --region REGION \
  --create-bucket-configuration LocationConstraint=REGION    # leave this line out for us-east-1
aws s3api put-public-access-block --bucket BUCKET --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-cors --bucket BUCKET --cors-configuration file://infra/s3/cors.json
aws s3api put-bucket-lifecycle-configuration --bucket BUCKET \
  --lifecycle-configuration file://infra/s3/lifecycle.json
```

- S3 encrypts new objects at rest by default (SSE-S3).
- Give the backend its own IAM user or role with `infra/s3/iam-policy.json` and nothing more. It can't
  delete originals, not even by mistake.
- Turn on versioning, which protects against accidents outside the application:
  `aws s3api put-bucket-versioning --bucket BUCKET --versioning-configuration Status=Enabled`
- Set `CYMBAL_MEDIA_BUCKET`, `CYMBAL_MEDIA_REGION` and the AWS credentials, see `.env.example`.
- The production image contains libvips with HEIC support, and FFmpeg for sounds. `backend/imaging/Dockerfile` has the same
  packages for development.
- The browser may load files only from the bucket's own address, which follows from the bucket and region.
  For services other than AWS it follows from `CYMBAL_MEDIA_ENDPOINT`. For yet another address, such as a CDN, set `CYMBAL_VAULT_FILE_ORIGINS`.

## When something goes wrong

- A picture stays on "Preparing": the worker retries up to five times within a few minutes, then
  marks it as failed. The log names the reason. The owner can start it again from the cymbal's page.
- `select * from messaging.outbox` shows waiting work. Rows with `failed_at` were given up.
