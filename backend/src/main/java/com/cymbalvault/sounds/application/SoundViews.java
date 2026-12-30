package com.cymbalvault.sounds.application;

import com.cymbalvault.sounds.domain.Flag;
import com.cymbalvault.sounds.domain.Readiness;
import com.cymbalvault.sounds.domain.Recording.CaptureMethod;
import com.cymbalvault.sounds.domain.RecordingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the owner sees. Links are secret and short-lived, and never part of a log. */
public final class SoundViews {

  /**
   * @param uses every type of cymbal, also those without any category yet
   */
  public record Categories(List<CategoryView> categories, List<TypeView> uses) {}

  public record CategoryView(UUID id, String key, String label, boolean builtIn) {}

  public record TypeView(String type, List<UseView> uses) {}

  public record UseView(UUID categoryId, boolean required, boolean active, Double x, Double y) {}

  /**
   * One line of the library.
   *
   * @param required how many categories have to be approved
   * @param approved how many of those are
   * @param waiting recordings that need the owner
   */
  public record Row(
      UUID cymbalId,
      String name,
      String type,
      BigDecimal diameterInches,
      Readiness readiness,
      int required,
      int approved,
      int waiting) {}

  /**
   * @param slots what belongs to this type of cymbal, in order
   * @param others recordings whose category no longer belongs to it. They are not public
   * @param unassigned files that were uploaded but belong to no category yet
   */
  public record Profile(
      UUID cymbalId,
      String type,
      Readiness readiness,
      List<Slot> slots,
      List<RecordingView> others,
      List<Unassigned> unassigned,
      int mostSeconds,
      int mostMegabytes) {}

  /**
   * @param x where the stick strikes this cymbal, or null when nothing strikes it
   * @param placed whether the owner has set this point for this cymbal
   * @param recordings the latest first
   */
  public record Slot(
      UUID categoryId,
      String key,
      String label,
      boolean required,
      Double x,
      Double y,
      boolean placed,
      List<RecordingView> recordings) {}

  public record Unassigned(UUID mediaId, String fileName, Instant uploadedAt, String link) {
    @Override
    public String toString() {
      return "Unassigned[mediaId=" + mediaId + "]";
    }
  }

  /**
   * @param live whether visitors hear one of its versions now
   * @param original the untouched file
   */
  public record RecordingView(
      UUID id,
      UUID categoryId,
      String fileName,
      RecordingStatus status,
      String failure,
      boolean live,
      CaptureMethod captureMethod,
      String deviceLabel,
      String microphone,
      String audioInterface,
      String notes,
      String codec,
      Integer sampleRate,
      Integer bitDepth,
      Integer channels,
      Double seconds,
      Instant createdAt,
      String createdBy,
      Instant decidedAt,
      String decidedBy,
      String original,
      List<TakeView> takes,
      long version) {
    @Override
    public String toString() {
      return "RecordingView[id=" + id + "]";
    }
  }

  /** Only finished versions, the latest first. */
  public record TakeView(
      UUID id,
      int number,
      Instant createdAt,
      boolean live,
      double from,
      double to,
      double gainDb,
      double peakBefore,
      double peakAfter,
      Double noiseDb,
      Set<Flag> flags,
      double seconds,
      List<Integer> peaks,
      List<Integer> sourcePeaks,
      String link) {
    @Override
    public String toString() {
      return "TakeView[id=" + id + "]";
    }
  }

  private SoundViews() {}
}
