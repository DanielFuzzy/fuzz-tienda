package com.cymbalvault.media.api;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** Lets another module work with the recordings of a cymbal. The originals are only ever read. */
public interface CymbalRecordings {

  /**
   * @param extension tells the format, which was recognised by the content: wav, flac, aiff, mp3,
   *     m4a, ogg or webm
   */
  record Source(
      UUID mediaId,
      UUID cymbalId,
      String fileName,
      String extension,
      long sizeBytes,
      Instant uploadedAt) {}

  /** Empty for unknown and removed files, and for everything that is no recording. */
  Optional<Source> source(UUID mediaId);

  /** Oldest first. */
  List<Source> of(Collection<UUID> cymbalIds);

  /** The original as a temporary file, which is gone afterwards. */
  <T> T withOriginal(UUID mediaId, Function<Path, T> use);

  /** Keeps a file that was made from a recording, beside it. */
  void keepWorkFile(UUID mediaId, UUID workId, String name, byte[] content, String contentType);

  byte[] readWorkFile(UUID mediaId, UUID workId, String name);

  /** A short-lived link to such a file. It is a secret: never log it. */
  String linkToWorkFile(UUID mediaId, UUID workId, String name);

  /** The same for the original. */
  String linkToOriginal(UUID mediaId);
}
