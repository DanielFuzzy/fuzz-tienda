package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Composition.Layout;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * A photo of a real place that cymbals are put in front of. Its file never changes; another photo
 * is another background.
 */
public record Background(UUID id, UUID fileId, Instant createdAt, Settings settings) {

  private static final int ATTEMPTS = 20;
  private static final double TOLERANCE = 1e-9;

  /**
   * @param views from where the place is seen. Close-ups ignore it, because it is blurred for them
   * @param placement where a cymbal goes, and how large one of the reference diameter appears
   * @param referenceInches the diameter that the size of the placement stands for, or null as long
   *     as the background has no scale
   */
  public record Settings(
      String name,
      Set<Profile> profiles,
      Set<StudioView> views,
      Placement placement,
      BigDecimal referenceInches,
      Light light,
      Variation variation,
      boolean enabled) {

    public Settings {
      profiles = Set.copyOf(profiles);
      views = Set.copyOf(views);
      if (profiles.isEmpty()) {
        throw new RuleViolationException(
            "background_without_use", "Say what the background is for");
      }
      if (!views.stream().allMatch(StudioView::whole)
          || (views.isEmpty() && profiles.stream().anyMatch(Profile::whole))) {
        throw new RuleViolationException(
            "background_without_view", "Say from where the background is seen");
      }
      if (referenceInches != null
          && (referenceInches.compareTo(BigDecimal.valueOf(4)) < 0
              || referenceInches.compareTo(BigDecimal.valueOf(30)) > 0)) {
        throw new RuleViolationException(
            "background_scale", "The diameter has to be between 4 and 30 inches");
      }
    }
  }

  public boolean suits(Profile profile, StudioView view) {
    return settings.enabled()
        && settings.profiles().contains(profile)
        && (!view.whole() || settings.views().contains(view));
  }

  /** Suits and leaves room for the whole cymbal at its true size. */
  public boolean holds(Subject subject) {
    return suits(subject.profile(), subject.view())
        && (!subject.view().whole() || inside(plain(subject), subject));
  }

  public boolean trueToSize(Subject subject) {
    return subject.view().whole()
        && settings.referenceInches() != null
        && subject.diameterInches() != null;
  }

  /**
   * The same seed gives the same layout. Differences that would push the cymbal out of the picture
   * or under the logo are drawn again.
   */
  public Layout layout(Subject subject, long seed) {
    Layout plain = plain(subject);
    if (!subject.view().whole()) {
      return plain;
    }
    SplittableRandom random = new SplittableRandom(seed);
    Variation limits = settings.variation();
    for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
      double framing = random.nextDouble() * limits.framing();
      double left = random.nextDouble() * framing;
      double top = random.nextDouble() * framing;
      double side = 1 - framing;
      // The cymbal belongs to the scene, so both are framed together.
      Layout varied =
          new Layout(
              (plain.x() + either(random, limits.across()) - left) / side,
              (plain.y() + either(random, limits.down()) - top) / side,
              plain.size() * (1 + either(random, limits.scale())) / side,
              either(random, limits.rotation()),
              left,
              top,
              side,
              plain.light());
      if (inside(varied, subject) && clearOfLogo(varied, subject)) {
        return varied;
      }
    }
    return plain;
  }

  private static double either(SplittableRandom random, double limit) {
    return (random.nextDouble() * 2 - 1) * limit;
  }

  private Layout plain(Subject subject) {
    Placement place = settings.placement();
    double size =
        trueToSize(subject)
            ? place.size()
                * subject.diameterInches().doubleValue()
                / settings.referenceInches().doubleValue()
            : place.size();
    return new Layout(place.x(), place.y(), size, 0, 0, 0, 1, settings.light());
  }

  private static boolean inside(Layout layout, Subject subject) {
    double width = subject.width();
    double height = subject.height();
    if (subject.profile() == Profile.HI_HAT_PAIR_OVERLAPPED) {
      // Unlike one round cymbal, a pair reaches further when it is turned.
      double turn = Math.toRadians(Math.abs(layout.rotation()));
      width = subject.width() * Math.cos(turn) + subject.height() * Math.sin(turn);
      height = subject.height() * Math.cos(turn) + subject.width() * Math.sin(turn);
    }
    double halfWidth = width * layout.size() / 2 - TOLERANCE;
    double halfHeight = height * layout.size() / 2 - TOLERANCE;
    return layout.x() >= halfWidth
        && layout.x() <= 1 - halfWidth
        && layout.y() >= halfHeight
        && layout.y() <= 1 - halfHeight;
  }

  /** What was cut out is round, so its lower right side is nearest to the corner of the panel. */
  private static boolean clearOfLogo(Layout layout, Subject subject) {
    double across =
        (1 - LogoPanel.WIDTH - layout.x()) / (subject.width() * layout.size() / 2 + 0.005);
    double down =
        (1 - LogoPanel.HEIGHT - layout.y()) / (subject.height() * layout.size() / 2 + 0.005);
    return Math.hypot(Math.max(across, 0), Math.max(down, 0)) > 1;
  }

  /**
   * One of those that can hold the subject, by chance, but another one than last time if there is a
   * choice.
   *
   * @param last the background of the previous picture, or null
   */
  public static Optional<Background> choose(
      List<Background> all, Subject subject, UUID last, long seed) {
    List<Background> fitting = all.stream().filter(each -> each.holds(subject)).toList();
    List<Background> others = fitting.stream().filter(each -> !each.id().equals(last)).toList();
    List<Background> candidates = others.isEmpty() ? fitting : others;
    return candidates.isEmpty()
        ? Optional.empty()
        : Optional.of(candidates.get(new SplittableRandom(seed).nextInt(candidates.size())));
  }
}
