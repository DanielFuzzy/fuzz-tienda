package com.cymbalvault.gifts.application;

import com.cymbalvault.gifts.application.GiftViews.ClaimStage;
import com.cymbalvault.gifts.application.GiftViews.ClaimView;
import com.cymbalvault.gifts.application.GiftViews.GiftView;
import com.cymbalvault.gifts.domain.Campaign;
import com.cymbalvault.gifts.domain.Claim;
import com.cymbalvault.gifts.domain.GiftDetails;
import com.cymbalvault.gifts.domain.GiftRepository;
import com.cymbalvault.gifts.domain.Stock;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's side: preparing gifts, and handing them over. */
@Service
public class GiftService {

  static final int LARGEST_PICTURE = 800;
  private static final int MOST_CLAIMS = 200;

  private final GiftRepository gifts;
  private final StudioPictures pictures;
  private final Clock clock;

  GiftService(GiftRepository gifts, StudioPictures pictures, Clock clock) {
    this.gifts = gifts;
    this.pictures = pictures;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<GiftView> all() {
    return gifts.all().stream().map(this::view).toList();
  }

  @Transactional(readOnly = true)
  public GiftView one(UUID id) {
    return view(gifts.find(id).orElseThrow(GiftService::noGift));
  }

  @Transactional
  public UUID create(GiftDetails details) {
    Campaign campaign = Campaign.draft(details, clock.instant());
    gifts.add(campaign);
    return campaign.id();
  }

  @Transactional
  public void edit(UUID id, long version, GiftDetails details) {
    change(id, version, (campaign, now) -> campaign.edit(details, gifts.stock(campaign, now), now));
  }

  /** Also begins a draft. */
  @Transactional
  public void resume(UUID id, long version) {
    change(id, version, Campaign::resume);
  }

  @Transactional
  public void pause(UUID id, long version) {
    change(id, version, Campaign::pause);
  }

  /** The file is stored first. If the rest fails, nothing refers to it. */
  @Transactional
  public void show(UUID id, byte[] upload) {
    gifts.find(id).orElseThrow(GiftService::noGift);
    byte[] png = pictures.prepare(upload, LARGEST_PICTURE);
    UUID file = UUID.randomUUID();
    pictures.keepSharedFile(file, png);
    Campaign campaign = gifts.lock(id).orElseThrow(GiftService::noGift);
    gifts.update(campaign.show(file, clock.instant()));
  }

  public byte[] picture(UUID id) {
    Campaign campaign = gifts.find(id).orElseThrow(GiftService::noGift);
    if (campaign.pictureId() == null) {
      throw noGift();
    }
    return pictures.readSharedFile(campaign.pictureId());
  }

  @Transactional(readOnly = true)
  public List<ClaimView> claims(String code) {
    Instant now = clock.instant();
    Map<UUID, String> names =
        gifts.all().stream().collect(Collectors.toMap(Campaign::id, each -> each.details().name()));
    String wanted = code == null || code.isBlank() ? null : code.strip().toUpperCase(Locale.ROOT);
    return gifts.claims(wanted, MOST_CLAIMS).stream()
        .map(claim ->
            new ClaimView(
                claim.id(),
                claim.campaignId(),
                names.get(claim.campaignId()),
                claim.code(),
                claim.expired(now) ? ClaimStage.EXPIRED : ClaimStage.valueOf(claim.state().name()),
                claim.foundAt(),
                claim.heldUntil()))
        .toList();
  }

  /** The visitor buys something, so the gift no longer expires. */
  @Transactional
  public void confirm(UUID claimId) {
    handle(
        claimId,
        campaign -> {
          Instant now = clock.instant();
          return claim -> claim.confirm(gifts.stock(campaign, now), now);
        });
  }

  @Transactional
  public void deliver(UUID claimId) {
    handle(claimId, _ -> claim -> claim.deliver(clock.instant()));
  }

  @Transactional
  public void release(UUID claimId) {
    handle(claimId, _ -> claim -> claim.release(clock.instant()));
  }

  /** Reads the claim again after the lock, because it may have changed while waiting for it. */
  private void handle(UUID claimId, Function<Campaign, Function<Claim, Claim>> step) {
    UUID campaignId = claim(claimId).campaignId();
    Campaign campaign = gifts.lock(campaignId).orElseThrow(GiftService::noGift);
    gifts.save(step.apply(campaign).apply(claim(claimId)));
  }

  private Claim claim(UUID id) {
    return gifts
        .claim(id)
        .orElseThrow(
            () -> new NotFoundException("gift_claim_not_found", "This gift code doesn't exist"));
  }

  private void change(UUID id, long version, BiFunction<Campaign, Instant, Campaign> step) {
    Campaign campaign = gifts.lock(id).orElseThrow(GiftService::noGift);
    if (campaign.version() != version) {
      throw new ConflictException(
          "stale_version", "This record was changed in the meantime. Reload it");
    }
    gifts.update(step.apply(campaign, clock.instant()));
  }

  private GiftView view(Campaign campaign) {
    Instant now = clock.instant();
    Stock stock = gifts.stock(campaign, now);
    return new GiftView(
        campaign.id(),
        campaign.details(),
        campaign.pictureId() != null,
        campaign.stage(now, stock),
        stock.available(),
        stock.reserved(),
        stock.delivered(),
        campaign.createdAt(),
        campaign.updatedAt(),
        campaign.version());
  }

  private static NotFoundException noGift() {
    return new NotFoundException("gift_not_found", "This gift doesn't exist");
  }
}
