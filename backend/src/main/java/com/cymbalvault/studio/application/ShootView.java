package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Pose;
import com.cymbalvault.studio.domain.ShootStatus;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.Shot.Scenery;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.ShotStatus;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Warmth;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything the owner sees about the photoshoots of one cymbal.
 *
 * @param painter whether new rooms can be painted, and by whom
 * @param photos what pictures can be made from. Only photos that were cut out and accepted
 * @param plan what a new photoshoot would make of them
 * @param stand what a new one would use
 * @param suggested the room whose light and view fit the photo that would be played
 * @param shoots the latest first
 */
public record ShootView(
    Painter painter,
    List<Photo> photos,
    Map<ShotRole, UUID> plan,
    Stand stand,
    ShootStyle suggested,
    List<Shoot> shoots) {

  /**
   * @param available false until an account that can paint has been set up
   */
  public record Painter(boolean available, String provider) {}

  /**
   * How a photo was taken.
   *
   * @param elevation from 90, straight above the cymbal, down to 0, level with it
   */
  public record Angle(int elevation, Pose.Fit fit, boolean holeFound, Light light, Warmth warmth) {
    static Angle of(Sight sight) {
      return sight == null
          ? null
          : new Angle(
              (int) Math.round(sight.pose().elevation()),
              sight.pose().fit(),
              sight.pose().holeFound(),
              sight.light(),
              sight.warmth());
    }
  }

  /**
   * @param preview a secret, short-lived link to the cymbal alone
   * @param roles what it can be used for
   * @param angle null while it was not measured, and for pairs
   */
  public record Photo(UUID id, StudioView view, String preview, List<ShotRole> roles, Angle angle) {
    @Override
    public String toString() {
      return "Photo[id=" + id + "]";
    }
  }

  /**
   * @param live whether visitors see any of its pictures now
   */
  public record Shoot(
      UUID id,
      ShootStyle style,
      UUID sceneId,
      Stand stand,
      ShootStatus status,
      String failure,
      boolean live,
      Instant createdAt,
      String createdBy,
      Instant approvedAt,
      String approvedBy,
      List<Picture> pictures,
      long version) {}

  /**
   * @param number the version among those for the same role
   * @param stand what is really in the picture
   * @param large a secret, short-lived link, or null while there is no picture
   * @param small the same, for lists
   * @param cymbal the cymbal alone, cut out, or null for close-ups
   * @param scenery how room and stand were matched to it, or null for close-ups and older ones
   * @param angle the same photo in words
   * @param lightMatches whether the light of the photo could have come from this room
   */
  public record Picture(
      UUID id,
      ShotRole role,
      int number,
      UUID photoId,
      ShotStatus status,
      String failure,
      Integer width,
      Integer height,
      Stand stand,
      Box box,
      Instant decidedAt,
      String decidedBy,
      boolean published,
      String large,
      String small,
      String cymbal,
      Scenery scenery,
      Angle angle,
      boolean lightMatches) {
    @Override
    public String toString() {
      return "Picture[id=" + id + "]";
    }
  }
}
