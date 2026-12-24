package com.cymbalvault.media.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.media.api.MediaUploaded;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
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
            photo.completeProcessing(Map.of(Variant.DETAIL, new VariantFacts(1, 1, 1)), SHOT, NOW))
        .isInstanceOf(IllegalArgumentException.class);

    photo.completeProcessing(allVariants(), SHOT, NOW);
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
    photo.completeProcessing(allVariants(), SHOT, NOW);
    assertThat(photo.details().takenOn()).isEqualTo(entered);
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

  private static MediaAsset request(MediaKind kind, FileFormat format, long size) {
    return MediaAsset.request(UUID.randomUUID(), null, kind, "file", format, size, NOW);
  }

  private static Map<Variant, VariantFacts> allVariants() {
    return Arrays.stream(Variant.values())
        .collect(Collectors.toMap(Function.identity(), _ -> new VariantFacts(4, 3, 12)));
  }
}
