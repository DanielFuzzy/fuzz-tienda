package com.cymbalvault.media.application;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/** Port to the private file store. The links it signs are secrets: never log them. */
public interface MediaStore {

  /** Lets a browser write one object of exactly this size, with these headers, for a short time. */
  record UploadPermission(String url, Map<String, String> headers, Instant expiresAt) {
    @Override
    public String toString() {
      return "UploadPermission[expiresAt=" + expiresAt + "]";
    }
  }

  /** The tag changes whenever the content does. */
  record StoredFile(long sizeBytes, String tag) {}

  UploadPermission allowUpload(String key, String contentType, long sizeBytes);

  Optional<StoredFile> find(String key);

  byte[] readStart(String key, int bytes);

  /** Copies an object only if its content still has the given tag. */
  void copy(String fromKey, String tag, String toKey, String contentType);

  void download(String key, Path target);

  void put(String key, byte[] content, String contentType);

  void delete(String key);

  /** A short-lived link for showing or playing an object. */
  String link(String key);

  /** A short-lived link that saves the object under the given name. */
  String downloadLink(String key, String fileName);
}
