package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.ShootStatus;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.ShotStatus;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.StudioView;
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
 * @param shoots the latest first
 */
public record ShootView(
    Painter painter,
    List<Photo> photos,
    Map<ShotRole, UUID> plan,
    Stand stand,
    List<Shoot> shoots) {

  /**
   * @param available false until an account that can paint has been set up
   */
  public record Painter(boolean available, String provider) {}

  /**
   * @param preview a secret, short-lived link to the cymbal alone
   * @param roles what it can be used for
   */
  public record Photo(UUID id, StudioView view, String preview, List<ShotRole> roles) {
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
      String cymbal) {
    @Override
    public String toString() {
      return "Picture[id=" + id + "]";
    }
  }
}
