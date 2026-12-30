package com.cymbalvault.media.domain;

import com.cymbalvault.media.api.Certainty;
import com.cymbalvault.media.api.MainPictureChosen;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.media.api.MediaProcessingFailed;
import com.cymbalvault.media.api.MediaUploaded;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * One photo or recording of a cymbal. It starts as permission to upload and becomes part of the
 * collection once the uploaded content has been checked. The original file is never changed.
 */
public final class MediaAsset extends AggregateRoot {

  private final UUID id;
  private final UUID intakeId;
  private final UUID derivedFromId;
  private final MediaKind kind;
  private final String fileName;
  private final long sizeBytes;
  private final Instant requestedAt;
  private final long version;

  private UUID sortedInto;
  private UUID cymbalId;
  private UUID acquisitionId;
  private MediaStatus status;
  private FileFormat format;
  private Instant uploadedAt;
  private String failure;
  private MediaDetails details;
  private Map<Variant, VariantFacts> variants;
  private List<String> codes;
  private Orientation orientation;
  private Instant coverChosenAt;
  private Instant removedAt;

  /** For the repository. New assets come from {@link #request}. */
  public MediaAsset(
      UUID id,
      UUID intakeId,
      UUID sortedInto,
      UUID derivedFromId,
      UUID cymbalId,
      UUID acquisitionId,
      MediaKind kind,
      MediaStatus status,
      String fileName,
      long sizeBytes,
      FileFormat format,
      Instant requestedAt,
      Instant uploadedAt,
      String failure,
      MediaDetails details,
      Map<Variant, VariantFacts> variants,
      List<String> codes,
      Orientation orientation,
      Instant coverChosenAt,
      Instant removedAt,
      long version) {
    this.id = id;
    this.intakeId = intakeId;
    this.sortedInto = sortedInto;
    this.derivedFromId = derivedFromId;
    this.cymbalId = cymbalId;
    this.acquisitionId = acquisitionId;
    this.kind = kind;
    this.status = status;
    this.fileName = fileName;
    this.sizeBytes = sizeBytes;
    this.format = format;
    this.requestedAt = requestedAt;
    this.uploadedAt = uploadedAt;
    this.failure = failure;
    this.details = details;
    this.variants = Map.copyOf(variants);
    this.codes = codes;
    this.orientation = orientation;
    this.coverChosenAt = coverChosenAt;
    this.removedAt = removedAt;
    this.version = version;
  }

  /** The acquisition is given for evidence and null for everything else. */
  public static MediaAsset request(
      UUID cymbalId,
      UUID acquisitionId,
      MediaKind kind,
      String fileName,
      FileFormat claimed,
      long sizeBytes,
      Instant now) {
    if ((kind == MediaKind.EVIDENCE) != (acquisitionId != null)) {
      throw new RuleViolationException(
          "evidence_needs_acquisition", "Evidence belongs to an acquisition");
    }
    return request(
        UUID.randomUUID(), null, cymbalId, acquisitionId, kind, fileName, claimed, sizeBytes, now);
  }

  /** For a file that arrives before its cymbal is registered. */
  public static MediaAsset requestForIntake(
      UUID intakeId,
      MediaKind kind,
      String fileName,
      FileFormat claimed,
      long sizeBytes,
      Instant now) {
    return request(
        UUID.randomUUID(), intakeId, null, null, kind, fileName, claimed, sizeBytes, now);
  }

  /** For a file that the application received itself, such as an attachment of an email. */
  public static MediaAsset receiveForIntake(
      UUID id,
      UUID intakeId,
      MediaKind kind,
      String fileName,
      FileFormat actual,
      long sizeBytes,
      Instant now) {
    String name = Text.shortened(fileName, 255);
    MediaAsset asset =
        request(
            id,
            intakeId,
            null,
            null,
            kind,
            name == null ? "attachment" : name,
            actual,
            sizeBytes,
            now);
    asset.confirmUpload(actual, now);
    return asset;
  }

  private static MediaAsset request(
      UUID id,
      UUID intakeId,
      UUID cymbalId,
      UUID acquisitionId,
      MediaKind kind,
      String fileName,
      FileFormat claimed,
      long sizeBytes,
      Instant now) {
    requireAccepted(kind, claimed);
    if (sizeBytes < 1) {
      throw new RuleViolationException("media_empty", "This file is empty");
    }
    if (sizeBytes > kind.maxBytes()) {
      throw new RuleViolationException(
          "media_too_large", "The file can be at most " + kind.maxMegabytes() + " MB");
    }
    return new MediaAsset(
        id,
        intakeId,
        null,
        null,
        cymbalId,
        acquisitionId,
        kind,
        MediaStatus.PENDING,
        Text.required(fileName, "File name", 255),
        sizeBytes,
        null,
        now,
        null,
        null,
        MediaDetails.NONE,
        Map.of(),
        null,
        Orientation.UNCHECKED,
        null,
        null,
        0);
  }

  /**
   * A finished picture that the vault made from this one. It is a PNG, which loses nothing, and
   * still needs its optimized versions. This picture stays as it is.
   */
  public MediaAsset deriveStudioPicture(UUID newId, String newName, long newSize, Instant now) {
    requireArrived();
    if (kind != MediaKind.PHOTO && kind != MediaKind.INSPECTION) {
      throw new RuleViolationException(
          "studio_needs_photo", "Studio pictures can only be made from photos");
    }
    if (cymbalId == null) {
      throw new RuleViolationException(
          "studio_needs_cymbal", "Register the cymbal before making studio pictures");
    }
    if (newSize < 1 || newSize > MediaKind.STUDIO.maxBytes()) {
      throw new IllegalArgumentException("A studio picture can't have " + newSize + " bytes");
    }
    MediaAsset made =
        new MediaAsset(
            newId,
            null,
            null,
            id,
            cymbalId,
            null,
            MediaKind.STUDIO,
            MediaStatus.PROCESSING,
            Text.required(newName, "File name", 255),
            newSize,
            FileFormat.PNG,
            now,
            now,
            null,
            MediaDetails.NONE.withTakenOn(details.takenOn()),
            Map.of(),
            null,
            Orientation.UNCHECKED,
            null,
            null,
            0);
    made.raise(new MediaUploaded(UUID.randomUUID(), now, newId, cymbalId));
    return made;
  }

  public static void requireAccepted(MediaKind kind, FileFormat format) {
    if (format == null || !kind.accepts(format)) {
      throw new RuleViolationException(
          "media_type_unsupported",
          switch (kind) {
            case PHOTO, INSPECTION -> "Use a JPEG, PNG, HEIC or WebP picture";
            case RECORDING -> "Use a WAV, FLAC, AIFF, MP3, M4A, Ogg or WebM recording";
            case EVIDENCE -> "Use a PDF, or a JPEG, PNG, HEIC or WebP picture";
            case STUDIO -> "Studio pictures are made from photos and can't be uploaded";
          });
    }
  }

  /** The content has arrived and is what the format says. Pictures still need optimizing. */
  public void confirmUpload(FileFormat actual, Instant now) {
    requireStatus(MediaStatus.PENDING);
    requireAccepted(kind, actual);
    format = actual;
    uploadedAt = now;
    status = actual.isImage() ? MediaStatus.PROCESSING : MediaStatus.READY;
    raise(new MediaUploaded(UUID.randomUUID(), now, id, cymbalId));
  }

  /**
   * A date the owner entered wins over the one found in the file.
   *
   * @param orientationInFile what the camera wrote, or null
   * @param codesInPicture the exact texts of its QR codes, or null when they could not be looked
   *     for. Then those from an earlier time stay
   */
  public void completeProcessing(
      Map<Variant, VariantFacts> made,
      LocalDate dateInFile,
      Integer orientationInFile,
      List<String> codesInPicture,
      Instant now) {
    requireStatus(MediaStatus.PROCESSING);
    if (made.size() != Variant.values().length) {
      throw new IllegalArgumentException("Every variant must exist before a picture is ready");
    }
    variants = Map.copyOf(made);
    if (codesInPicture != null) {
      codes = List.copyOf(codesInPicture);
    }
    orientation = orientation.withInFile(orientationInFile);
    if (details.takenOn() == null) {
      details = details.withTakenOn(dateInFile);
    }
    status = MediaStatus.READY;
    raise(new MediaProcessingCompleted(UUID.randomUUID(), now, id, cymbalId, currentIntake()));
  }

  public void failProcessing(String reason, Instant now) {
    requireStatus(MediaStatus.PROCESSING);
    status = MediaStatus.FAILED;
    failure = reason;
    raise(new MediaProcessingFailed(UUID.randomUUID(), now, id, cymbalId, currentIntake()));
  }

  public void retryProcessing() {
    requireStatus(MediaStatus.FAILED);
    status = MediaStatus.PROCESSING;
    failure = null;
  }

  /** Whether somebody should look which way up it belongs before it is prepared. */
  public boolean needsOrientation() {
    return showsCymbal()
        && status == MediaStatus.PROCESSING
        && orientation.status() == Orientation.Status.UNCHECKED;
  }

  /**
   * Takes an automatic answer. It never replaces a decision of the owner.
   *
   * @param turned whether the photo is upside down, or null when that can't be told
   */
  public void judgeOrientation(Boolean turned, Certainty certainty, int method) {
    if (!needsOrientation()) {
      throw new ConflictException(
          "media_state_changed", "This file is no longer in the expected state. Reload it");
    }
    orientation = Orientation.judged(turned, certainty, method);
  }

  /**
   * The owner decides which way up the photo belongs.
   *
   * @param turned by 180 degrees, compared with the original
   * @return whether it has to be prepared again
   */
  public boolean confirmOrientation(boolean turned) {
    if (!showsCymbal()) {
      throw new RuleViolationException("orientation_not_possible", "Only photos can be turned");
    }
    requireStatus(MediaStatus.READY);
    boolean different = turned != orientation.turned();
    orientation = orientation.confirmed(turned);
    if (different) {
      status = MediaStatus.PROCESSING;
    }
    return different;
  }

  public void describe(MediaDetails newDetails) {
    requireArrived();
    if (kind != MediaKind.RECORDING && newDetails.describesRecording()) {
      throw new RuleViolationException(
          "not_a_recording", "Only recordings have a microphone, distance, room and technique");
    }
    details = newDetails;
  }

  /** A photo as it came from a camera. The label of the cymbal can be in it. */
  public boolean showsCymbal() {
    return kind == MediaKind.PHOTO || kind == MediaKind.INSPECTION;
  }

  public boolean canBeCover() {
    return (kind == MediaKind.PHOTO || kind == MediaKind.STUDIO) && status == MediaStatus.READY;
  }

  /** The most recently chosen photo represents the cymbal. */
  public void chooseAsCover(Instant now) {
    if (!canBeCover()) {
      throw new RuleViolationException(
          "cover_not_possible", "Only a finished photo can represent the cymbal");
    }
    coverChosenAt = now;
    if (cymbalId != null) {
      raise(new MainPictureChosen(UUID.randomUUID(), now, id, cymbalId));
    }
  }

  /** Moves a waiting file to another intake. Its keys keep the one it arrived in. */
  public void sortInto(UUID otherIntakeId) {
    if (intakeId == null || cymbalId != null) {
      throw new ConflictException("media_attached", "This file already belongs to a cymbal");
    }
    sortedInto = otherIntakeId;
  }

  /** Gives a file from an intake its place. Its keys stay the same, so nothing is moved. */
  public void attach(UUID newCymbalId, UUID newAcquisitionId) {
    if (intakeId == null || cymbalId != null) {
      throw new ConflictException("media_attached", "This file already belongs to a cymbal");
    }
    if (kind == MediaKind.EVIDENCE && newAcquisitionId == null) {
      throw new RuleViolationException(
          "evidence_needs_acquisition",
          "Record the purchase as well, so that the receipts and screenshots have a place");
    }
    cymbalId = newCymbalId;
    acquisitionId = kind == MediaKind.EVIDENCE ? newAcquisitionId : null;
  }

  /** Hides the asset. Its files stay, because originals are kept as evidence. */
  public void remove(Instant now) {
    removedAt = now;
  }

  public void requireVersion(long expected) {
    if (version != expected) {
      throw new ConflictException(
          "stale_version", "This file was changed in the meantime. Reload it");
    }
  }

  /** Where the browser may write. Nothing here counts until it has been checked and copied. */
  public String temporaryKey() {
    return "temporary/" + id + "/upload";
  }

  public String originalKey() {
    return folder() + "original." + format.extension();
  }

  public String variantKey(Variant variant) {
    return folder() + variant.name().toLowerCase(Locale.ROOT) + ".webp";
  }

  /** A file that belongs to work on this picture. The original beside it stays untouched. */
  public String workFileKey(UUID workId, String name) {
    return folder() + "studio/" + workId + "/" + name;
  }

  private String folder() {
    if (intakeId != null) {
      return "intake/" + intakeId + "/" + id + "/";
    }
    return switch (kind) {
      case PHOTO, INSPECTION, STUDIO -> "cymbals/" + cymbalId + "/images/" + id + "/";
      case RECORDING -> "cymbals/" + cymbalId + "/audio/" + id + "/";
      case EVIDENCE -> "acquisitions/" + acquisitionId + "/evidence/" + id + "/";
    };
  }

  private void requireArrived() {
    if (status == MediaStatus.PENDING) {
      throw new RuleViolationException("upload_missing", "This file has not been uploaded yet");
    }
  }

  private void requireStatus(MediaStatus required) {
    if (status != required) {
      throw new ConflictException(
          "media_state_changed", "This file is no longer in the expected state. Reload it");
    }
  }

  public UUID id() {
    return id;
  }

  /** Where the file arrived. Null for one that was uploaded straight to a cymbal. */
  public UUID intakeId() {
    return intakeId;
  }

  /** The intake it belongs to now, even after its cymbal is registered. */
  public UUID currentIntake() {
    return sortedInto == null ? intakeId : sortedInto;
  }

  /** The intake it was moved to, or null while it is still in the first one. */
  public UUID sortedInto() {
    return sortedInto;
  }

  /** The picture a studio picture was made from. Null for everything else. */
  public UUID derivedFromId() {
    return derivedFromId;
  }

  /** Null while the file waits in an intake. */
  public UUID cymbalId() {
    return cymbalId;
  }

  public UUID acquisitionId() {
    return acquisitionId;
  }

  public MediaKind kind() {
    return kind;
  }

  public MediaStatus status() {
    return status;
  }

  public String fileName() {
    return fileName;
  }

  public long sizeBytes() {
    return sizeBytes;
  }

  public FileFormat format() {
    return format;
  }

  public Instant requestedAt() {
    return requestedAt;
  }

  public Instant uploadedAt() {
    return uploadedAt;
  }

  public String failure() {
    return failure;
  }

  public MediaDetails details() {
    return details;
  }

  public Map<Variant, VariantFacts> variants() {
    return variants;
  }

  /** The exact texts of the QR codes in the picture. Null when nobody has looked. */
  public List<String> codes() {
    return codes;
  }

  public Orientation orientation() {
    return orientation;
  }

  public Instant coverChosenAt() {
    return coverChosenAt;
  }

  public Instant removedAt() {
    return removedAt;
  }

  public long version() {
    return version;
  }
}
