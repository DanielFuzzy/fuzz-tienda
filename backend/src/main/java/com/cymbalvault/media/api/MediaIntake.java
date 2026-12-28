package com.cymbalvault.media.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Takes files in before the cymbal they show is registered. They wait under an id the caller
 * chooses, until they are attached to a cymbal or discarded.
 */
public interface MediaIntake {

  enum Purpose {
    PHOTO,
    INSPECTION,
    EVIDENCE
  }

  /** The address is a secret: never log it. */
  record Permission(
      UUID mediaId, String uploadUrl, Map<String, String> headers, Instant expiresAt) {
    @Override
    public String toString() {
      return "Permission[mediaId=" + mediaId + "]";
    }
  }

  enum State {
    PREPARING,
    USABLE,
    UNUSABLE
  }

  /**
   * @param codes the exact texts of the QR codes in a picture, as far as they could be read
   */
  record IntakeFile(
      UUID mediaId,
      String fileName,
      Purpose purpose,
      State state,
      boolean document,
      long bytes,
      List<String> codes) {}

  record Content(byte[] bytes, String contentType) {}

  Permission allowUpload(
      UUID intakeId, Purpose purpose, String fileName, String contentType, long sizeBytes);

  /**
   * Keeps a file that the application received itself. A picture becomes a photo, a PDF evidence.
   * Storing the same id again changes nothing.
   *
   * @return false when it is neither, or too large
   */
  boolean store(UUID newMediaId, UUID intakeId, String fileName, byte[] content);

  /** Everything that has arrived, oldest first. */
  List<IntakeFile> files(UUID intakeId);

  /** Where photos wait that show a QR code with exactly this content. */
  List<UUID> waitingWith(String code);

  /** A PDF as it is, or the mid-sized version of a picture, which carries no location. */
  Content read(UUID mediaId);

  /**
   * Makes a finished photo the main picture, unless the owner has already chosen one. Does nothing
   * for files that can't be one.
   */
  void suggestCover(UUID intakeId, UUID mediaId);

  /**
   * Moves files that arrived together to intakes of their own. Joins the caller's transaction.
   * Files that wait elsewhere are left alone.
   */
  void sort(UUID fromIntakeId, Map<UUID, List<UUID>> mediaIdsByIntake);

  /** Joins the caller's transaction. The acquisition may be null when there is no evidence. */
  void attach(UUID intakeId, UUID cymbalId, UUID acquisitionId);

  /** Hides the files. Like all removed files they stay in the bucket. */
  void discard(UUID intakeId);
}
