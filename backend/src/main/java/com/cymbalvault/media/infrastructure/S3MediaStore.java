package com.cymbalvault.media.infrastructure;

import com.cymbalvault.media.application.MediaStore;
import com.cymbalvault.shared.domain.ConflictException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@Component
class S3MediaStore implements MediaStore {

  /** Long enough to start a large upload on a slow line; a running one is not cut off. */
  private static final Duration UPLOAD_VALIDITY = Duration.ofMinutes(10);

  private static final Duration LINK_VALIDITY = Duration.ofMinutes(15);

  private final S3Client s3;
  private final S3Presigner presigner;
  private final String bucket;

  S3MediaStore(S3Client s3, S3Presigner presigner, MediaProperties properties) {
    this.s3 = s3;
    this.presigner = presigner;
    this.bucket = properties.bucket();
  }

  @Override
  public UploadPermission allowUpload(String key, String contentType, long sizeBytes) {
    PresignedPutObjectRequest signed =
        presigner.presignPutObject(presign ->
            presign
                .signatureDuration(UPLOAD_VALIDITY)
                .putObjectRequest(put ->
                    put.bucket(bucket).key(key).contentType(contentType).contentLength(sizeBytes)));
    return new UploadPermission(
        signed.url().toExternalForm(), Map.of("Content-Type", contentType), signed.expiration());
  }

  @Override
  public Optional<StoredFile> find(String key) {
    try {
      HeadObjectResponse head = s3.headObject(request -> request.bucket(bucket).key(key));
      return Optional.of(new StoredFile(head.contentLength(), head.eTag()));
    } catch (S3Exception exception) {
      if (exception.statusCode() == 404) {
        return Optional.empty();
      }
      throw exception;
    }
  }

  @Override
  public byte[] readStart(String key, int bytes) {
    return s3.getObjectAsBytes(
            request -> request.bucket(bucket).key(key).range("bytes=0-" + (bytes - 1)))
        .asByteArray();
  }

  @Override
  public void copy(String fromKey, String tag, String toKey, String contentType) {
    try {
      s3.copyObject(request ->
          request
              .sourceBucket(bucket)
              .sourceKey(fromKey)
              .copySourceIfMatch(tag)
              .destinationBucket(bucket)
              .destinationKey(toKey)
              .metadataDirective(MetadataDirective.REPLACE)
              .contentType(contentType));
    } catch (S3Exception exception) {
      if (exception.statusCode() == 412) {
        throw new ConflictException(
            "upload_changed", "The file changed while it was being checked. Upload it again");
      }
      throw exception;
    }
  }

  @Override
  public void download(String key, Path target) {
    try (InputStream content = s3.getObject(request -> request.bucket(bucket).key(key))) {
      Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  @Override
  public void put(String key, byte[] content, String contentType) {
    s3.putObject(
        request -> request.bucket(bucket).key(key).contentType(contentType),
        RequestBody.fromBytes(content));
  }

  @Override
  public void delete(String key) {
    s3.deleteObject(request -> request.bucket(bucket).key(key));
  }

  @Override
  public String link(String key) {
    return sign(key, null);
  }

  @Override
  public String downloadLink(String key, String fileName) {
    String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
    return sign(key, "attachment; filename*=UTF-8''" + encoded);
  }

  private String sign(String key, String disposition) {
    return presigner
        .presignGetObject(presign ->
            presign
                .signatureDuration(LINK_VALIDITY)
                .getObjectRequest(
                    get -> get.bucket(bucket).key(key).responseContentDisposition(disposition)))
        .url()
        .toExternalForm();
  }
}
