package com.cymbalvault.studio.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** Which photo becomes which picture. What no photo shows is left out instead of made up. */
public final class ShotPlan {

  /** Flatter than this, a cymbal is seen from its side. */
  private static final double FROM_THE_SIDE = 0.45;

  private static final double FROM_THE_DRUMS = 40;
  private static final double FEW_PIXELS = 1000;

  /** Straight enough for the area around the bell to be cut out of the middle. */
  private static final double STRAIGHT_ON = 0.9;

  /**
   * @param roundness null for close-ups
   * @param pixels how large the cymbal is in the photo
   * @param sight null until it was measured, and for pairs
   */
  public record Candidate(
      UUID photoId, StudioView view, Double roundness, double pixels, Sight sight) {}

  private ShotPlan() {}

  /** Roles without a suitable photo are absent. */
  public static Map<ShotRole, UUID> of(List<Candidate> photos) {
    List<Candidate> left =
        new ArrayList<>(
            photos.stream()
                .sorted(Comparator.comparingDouble(Candidate::pixels).reversed())
                .toList());
    Map<ShotRole, UUID> plan = new EnumMap<>(ShotRole.class);
    // Straight on shows the most, and each photo is a view of its own.
    take(left, each -> each.view() == StudioView.FRONT)
        .or(() -> take(left, ShotPlan::atAnAngle))
        .ifPresent(photo -> plan.put(ShotRole.HERO, photo.photoId()));
    take(left, each -> each.view() == StudioView.ISOMETRIC && !atAnAngle(each))
        .ifPresent(photo -> plan.put(ShotRole.SIDE_PROFILE, photo.photoId()));
    take(left, ShotPlan::atAnAngle)
        .or(() -> take(left, each -> each.view() == StudioView.FRONT))
        .ifPresent(photo -> plan.put(ShotRole.ALTERNATE, photo.photoId()));
    take(left, each -> each.view() == StudioView.BACK)
        .ifPresent(photo -> plan.put(ShotRole.REVERSE, photo.photoId()));
    take(left, each -> !each.view().whole())
        .map(Candidate::photoId)
        .or(() ->
            photos.stream().filter(ShotPlan::showsTheBell).findFirst().map(Candidate::photoId))
        .ifPresent(photo -> plan.put(ShotRole.DETAIL, photo));
    // The same photo may also be another picture, because this one is not among the photos.
    photos.stream()
        .filter(photo -> suits(ShotRole.PLAYING, photo))
        .min(Comparator.comparingDouble(ShotPlan::awayFromPlaying))
        .ifPresent(photo -> plan.put(ShotRole.PLAYING, photo.photoId()));
    return plan;
  }

  /** The owner may choose otherwise, but not something that a photo doesn't show. */
  public static boolean suits(ShotRole role, Candidate photo) {
    return switch (role) {
      case HERO -> photo.view().whole();
      case ALTERNATE, PLAYING ->
          photo.view() == StudioView.FRONT || photo.view() == StudioView.ISOMETRIC;
      case REVERSE -> photo.view() == StudioView.BACK;
      case SIDE_PROFILE -> photo.view() == StudioView.ISOMETRIC;
      case DETAIL -> !photo.view().whole() || showsTheBell(photo);
    };
  }

  /** Degrees from where a drummer looks, and what else speaks against a photo in degrees too. */
  private static double awayFromPlaying(Candidate photo) {
    double elevation = photo.roundness() == null ? 90 : Pose.elevation(photo.roundness());
    double away = Math.abs(elevation - FROM_THE_DRUMS);
    if (photo.sight() == null || !photo.sight().pose().holeFound()) {
      away += 12;
    }
    if (photo.sight() != null && !photo.sight().pose().canStand()) {
      away += 25;
    }
    return away + Math.clamp((FEW_PIXELS - photo.pixels()) / 20, 0, 40);
  }

  private static boolean showsTheBell(Candidate photo) {
    return photo.view() == StudioView.FRONT
        && photo.roundness() != null
        && photo.roundness() >= STRAIGHT_ON;
  }

  private static boolean atAnAngle(Candidate photo) {
    return photo.view() == StudioView.ISOMETRIC
        && (photo.roundness() == null || photo.roundness() >= FROM_THE_SIDE);
  }

  private static Optional<Candidate> take(List<Candidate> left, Predicate<Candidate> suitable) {
    Optional<Candidate> found = left.stream().filter(suitable).findFirst();
    found.ifPresent(left::remove);
    return found;
  }
}
