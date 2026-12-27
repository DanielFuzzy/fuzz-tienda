package com.cymbalvault.gifts.application;

import com.cymbalvault.gifts.application.GiftViews.FoundableGift;
import com.cymbalvault.gifts.application.GiftViews.OwnClaim;
import com.cymbalvault.gifts.domain.Campaign;
import com.cymbalvault.gifts.domain.Claim;
import com.cymbalvault.gifts.domain.Figure;
import com.cymbalvault.gifts.domain.GiftDetails;
import com.cymbalvault.gifts.domain.GiftRepository;
import com.cymbalvault.gifts.domain.Stage;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The visitors' side. A visitor is a random text from a cookie, or null before the first find. Only
 * its fingerprint is stored.
 */
@Service
public class GiftFinder {

  /** For one gift, by everybody together. Somebody without cookies looks like a new visitor. */
  static final int MOST_PER_MINUTE = 10;

  /** Without letters and digits that are easily confused. */
  private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

  private static final int CODE_LENGTH = 5;

  private final GiftRepository gifts;
  private final StudioPictures pictures;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  GiftFinder(GiftRepository gifts, StudioPictures pictures, Clock clock) {
    this.gifts = gifts;
    this.pictures = pictures;
    this.clock = clock;
  }

  /** What can be found now, and what this visitor has found already, even if none is left. */
  @Transactional(readOnly = true)
  public List<FoundableGift> visible(String visitor) {
    Instant now = clock.instant();
    Map<UUID, Claim> own = visitor == null ? Map.of() : gifts.claimsOf(fingerprint(visitor));
    return gifts.all().stream()
        .filter(campaign -> visible(campaign, own.get(campaign.id()), now))
        .map(campaign -> view(campaign, own.get(campaign.id()), now))
        .toList();
  }

  /**
   * Holds a piece. Finding the same gift again gives the same answer and takes nothing more. After
   * the time is over it can be found again, if one is left.
   */
  @Transactional
  public OwnClaim discover(UUID id, String visitor) {
    Campaign campaign = gifts.lock(id).orElseThrow(GiftFinder::unavailable);
    // After the lock, because others may have been first.
    Instant now = clock.instant();
    String fingerprint = fingerprint(visitor);
    Claim known = gifts.claimOf(id, fingerprint).orElse(null);
    if (known != null && known.promised(now)) {
      return own(known);
    }
    if (known != null && !known.expired(now)
        || campaign.stage(now, gifts.stock(campaign, now)) != Stage.ACTIVE) {
      throw unavailable();
    }
    if (gifts.heldSince(id, now.minus(Duration.ofMinutes(1))) >= MOST_PER_MINUTE) {
      throw new ConflictException(
          "gift_busy", "Many visitors are here right now. Try again in a minute");
    }
    Duration time = Duration.ofHours(campaign.details().holdHours());
    Claim held =
        known == null ? Claim.hold(id, newCode(), fingerprint, time, now) : known.renew(time, now);
    gifts.save(held);
    return own(held);
  }

  @Transactional(readOnly = true)
  public byte[] picture(UUID id, String visitor) {
    Campaign campaign = gifts.find(id).orElseThrow(GiftFinder::noPicture);
    Claim own = visitor == null ? null : gifts.claimOf(id, fingerprint(visitor)).orElse(null);
    if (campaign.details().figure() != Figure.OWN || !visible(campaign, own, clock.instant())) {
      throw noPicture();
    }
    return pictures.readSharedFile(campaign.pictureId());
  }

  private boolean visible(Campaign campaign, Claim own, Instant now) {
    if (own != null && !own.expired(now)) {
      return own.promised(now);
    }
    return campaign.stage(now, gifts.stock(campaign, now)) == Stage.ACTIVE;
  }

  private static FoundableGift view(Campaign campaign, Claim own, Instant now) {
    GiftDetails details = campaign.details();
    return new FoundableGift(
        campaign.id(),
        details.name(),
        details.description(),
        details.figure(),
        details.placement(),
        own != null && own.promised(now) ? own(own) : null);
  }

  private static OwnClaim own(Claim claim) {
    return new OwnClaim(
        claim.code(), claim.state() == Claim.State.CONFIRMED ? null : claim.heldUntil());
  }

  private String newCode() {
    while (true) {
      StringBuilder code = new StringBuilder("FUZZ-");
      for (int i = 0; i < CODE_LENGTH; i++) {
        code.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
      }
      if (!gifts.codeExists(code.toString())) {
        return code.toString();
      }
    }
  }

  private static String fingerprint(String visitor) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(visitor.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  /** The same answer whether it is over, used up or never existed. */
  private static ConflictException unavailable() {
    return new ConflictException("gift_unavailable", "This gift is no longer available");
  }

  private static NotFoundException noPicture() {
    return new NotFoundException("gift_not_found", "This gift doesn't exist");
  }
}
