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

  /** Straight enough for the area around the bell to be cut out of the middle. */
  private static final double STRAIGHT_ON = 0.9;

  /**
   * @param roundness null for close-ups
   * @param pixels how large the cymbal is in the photo
   */
  public record Candidate(UUID photoId, StudioView view, Double roundness, double pixels) {}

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
    return plan;
  }

  /** The owner may choose otherwise, but not something that a photo doesn't show. */
  public static boolean suits(ShotRole role, Candidate photo) {
    return switch (role) {
      case HERO -> photo.view().whole();
      case ALTERNATE -> photo.view() == StudioView.FRONT || photo.view() == StudioView.ISOMETRIC;
      case REVERSE -> photo.view() == StudioView.BACK;
      case SIDE_PROFILE -> photo.view() == StudioView.ISOMETRIC;
      case DETAIL -> !photo.view().whole() || showsTheBell(photo);
    };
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
