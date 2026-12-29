package com.cymbalvault.media.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.media.api.Certainty;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.media.api.MediaUploaded;
import com.cymbalvault.media.domain.Orientation.Status;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class MediaAssetTest {

  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
  private static final LocalDate SHOT = LocalDate.of(2024, 5, 17);

  @Test
  void checksKindTypeAndSizeBeforeAnythingIsUploaded() {
    assertThatThrownBy(() -> request(MediaKind.PHOTO, FileFormat.WAV, 10))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> request(MediaKind.RECORDING, FileFormat.JPEG, 10))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> request(MediaKind.PHOTO, FileFormat.JPEG, 50_000_001))
        .hasMessage("The file can be at most 50 MB");
    assertThatThrownBy(() -> request(MediaKind.PHOTO, FileFormat.JPEG, 0))
        .hasMessage("This file is empty");
  }

  @Test
  void pictureIsReadyOnlyWithEveryVariant() {
    MediaAsset photo = request(MediaKind.PHOTO, FileFormat.JPEG, 10);
    photo.confirmUpload(FileFormat.HEIC, NOW);
    assertThat(photo.status()).isEqualTo(MediaStatus.PROCESSING);
    assertThat(photo.originalKey()).endsWith("/images/" + photo.id() + "/original.heic");
    assertThatThrownBy(() ->
            photo.completeProcessing(
                Map.of(Variant.DETAIL, new VariantFacts(1, 1, 1)), SHOT, 1, List.of(), NOW))
        .isInstanceOf(IllegalArgumentException.class);

    photo.completeProcessing(allVariants(), SHOT, 1, List.of(), NOW);
    assertThat(photo.status()).isEqualTo(MediaStatus.READY);
    assertThat(photo.details().takenOn()).isEqualTo(SHOT);
    assertThat(photo.pullEvents())
        .hasExactlyElementsOfTypes(MediaUploaded.class, MediaProcessingCompleted.class);
  }

  @Test
  void ownersDateWinsOverTheOneInTheFile() {
    MediaAsset photo = request(MediaKind.PHOTO, FileFormat.JPEG, 10);
    photo.confirmUpload(FileFormat.JPEG, NOW);
    LocalDate entered = LocalDate.of(2020, 1, 1);
    photo.describe(new MediaDetails("Bell", entered, null, null, null, null));
    photo.completeProcessing(allVariants(), SHOT, 1, List.of(), NOW);
    assertThat(photo.details().takenOn()).isEqualTo(entered);
  }

  @Test
  void onlyACertainAnswerTurnsAPhoto() {
    MediaAsset upsideDown = arrived(MediaKind.PHOTO);
    upsideDown.judgeOrientation(true, Certainty.HIGH, 1);
    assertThat(upsideDown.orientation())
        .isEqualTo(new Orientation(Status.AUTOMATIC, true, Certainty.HIGH, 1, null));

    MediaAsset upright = arrived(MediaKind.INSPECTION);
    upright.judgeOrientation(false, Certainty.HIGH, 1);
    assertThat(upright.orientation().status()).isEqualTo(Status.AUTOMATIC);
    assertThat(upright.orientation().turned()).isFalse();

    MediaAsset doubtful = arrived(MediaKind.PHOTO);
    doubtful.judgeOrientation(true, Certainty.MEDIUM, 1);
    assertThat(doubtful.orientation().status()).isEqualTo(Status.UNCERTAIN);
    assertThat(doubtful.orientation().turned()).isFalse();

    MediaAsset illegible = arrived(MediaKind.PHOTO);
    illegible.judgeOrientation(null, Certainty.HIGH, 1);
    assertThat(illegible.orientation().status()).isEqualTo(Status.UNCERTAIN);
  }

  @Test
  void theOwnerHasTheLastWordAboutTheOrientation() {
    MediaAsset photo = arrived(MediaKind.PHOTO);
    photo.judgeOrientation(true, Certainty.HIGH, 1);
    assertThatThrownBy(() -> photo.confirmOrientation(false)).isInstanceOf(ConflictException.class);
    photo.completeProcessing(allVariants(), SHOT, 6, List.of("FT-1"), NOW);
    assertThat(photo.orientation().inFile()).isEqualTo(6);

    assertThat(photo.confirmOrientation(true)).as("as it is").isFalse();
    assertThat(photo.status()).isEqualTo(MediaStatus.READY);
    assertThat(photo.confirmOrientation(false)).isTrue();
    assertThat(photo.status()).isEqualTo(MediaStatus.PROCESSING);
    assertThat(photo.needsOrientation()).isFalse();
    assertThatThrownBy(() -> photo.judgeOrientation(true, Certainty.HIGH, 1))
        .isInstanceOf(ConflictException.class);
    photo.completeProcessing(allVariants(), SHOT, 6, null, NOW);
    assertThat(photo.orientation().status()).isEqualTo(Status.CONFIRMED);
    assertThat(photo.codes()).as("known from before").containsExactly("FT-1");

    MediaAsset made = photo.deriveStudioPicture(UUID.randomUUID(), "front.png", 20, NOW);
    assertThat(made.needsOrientation()).isFalse();
    assertThatThrownBy(() -> made.confirmOrientation(true))
        .isInstanceOf(RuleViolationException.class);
  }

  private static MediaAsset arrived(MediaKind kind) {
    MediaAsset photo = request(kind, FileFormat.JPEG, 10);
    photo.confirmUpload(FileFormat.JPEG, NOW);
    return photo;
  }

  @Test
  void recordingNeedsNoProcessingAndKeepsItsFormat() {
    MediaAsset recording = request(MediaKind.RECORDING, FileFormat.WAV, 10);
    recording.confirmUpload(FileFormat.FLAC, NOW);
    assertThat(recording.status()).isEqualTo(MediaStatus.READY);
    assertThat(recording.originalKey()).contains("/audio/").endsWith("original.flac");
    assertThatThrownBy(() -> recording.chooseAsCover(NOW))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void onlyFailedPicturesAreRetried() {
    MediaAsset photo = request(MediaKind.INSPECTION, FileFormat.PNG, 10);
    photo.confirmUpload(FileFormat.PNG, NOW);
    assertThatThrownBy(photo::retryProcessing).isInstanceOf(ConflictException.class);
    photo.failProcessing("Broken", NOW);
    photo.retryProcessing();
    assertThat(photo.status()).isEqualTo(MediaStatus.PROCESSING);
    assertThat(photo.failure()).isNull();
  }

  @Test
  void studioPictureIsANewPictureBesideItsSource() {
    MediaAsset photo = request(MediaKind.PHOTO, FileFormat.JPEG, 10);
    UUID newId = UUID.randomUUID();
    assertThatThrownBy(() -> photo.deriveStudioPicture(newId, "front.png", 20, NOW))
        .as("nothing has arrived yet")
        .isInstanceOf(RuleViolationException.class);
    photo.confirmUpload(FileFormat.JPEG, NOW);
    photo.completeProcessing(allVariants(), SHOT, 1, List.of(), NOW);

    MediaAsset made = photo.deriveStudioPicture(newId, "front.png", 20, NOW);
    assertThat(made.derivedFromId()).isEqualTo(photo.id());
    assertThat(made.cymbalId()).isEqualTo(photo.cymbalId());
    assertThat(made.status()).isEqualTo(MediaStatus.PROCESSING);
    assertThat(made.originalKey()).endsWith("/images/" + newId + "/original.png");
    assertThat(made.details().takenOn()).isEqualTo(SHOT);
    assertThat(photo.status()).isEqualTo(MediaStatus.READY);
    assertThatThrownBy(() -> made.deriveStudioPicture(UUID.randomUUID(), "again.png", 20, NOW))
        .hasMessage("Studio pictures can only be made from photos");
    assertThatThrownBy(() -> request(MediaKind.STUDIO, FileFormat.PNG, 10))
        .hasMessage("Studio pictures are made from photos and can't be uploaded");
  }

  @Test
  void studioPictureNeedsARegisteredCymbal() {
    MediaAsset waiting =
        MediaAsset.requestForIntake(
            UUID.randomUUID(), MediaKind.PHOTO, "file", FileFormat.JPEG, 10, NOW);
    waiting.confirmUpload(FileFormat.JPEG, NOW);
    assertThatThrownBy(() -> waiting.deriveStudioPicture(UUID.randomUUID(), "a.png", 20, NOW))
        .hasMessage("Register the cymbal before making studio pictures");
  }

  private static MediaAsset request(MediaKind kind, FileFormat format, long size) {
    return MediaAsset.request(UUID.randomUUID(), null, kind, "file", format, size, NOW);
  }

  private static Map<Variant, VariantFacts> allVariants() {
    return Arrays.stream(Variant.values())
        .collect(Collectors.toMap(Function.identity(), _ -> new VariantFacts(4, 3, 12)));
  }
}
