package com.cymbalvault.studio.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.api.PublishedShoots;
import com.cymbalvault.studio.api.ScenePainter;
import com.cymbalvault.studio.application.ShootView.Angle;
import com.cymbalvault.studio.application.ShootView.Painter;
import com.cymbalvault.studio.application.ShootView.Photo;
import com.cymbalvault.studio.application.ShootView.Picture;
import com.cymbalvault.studio.domain.Photoshoot;
import com.cymbalvault.studio.domain.PhotoshootRepository;
import com.cymbalvault.studio.domain.PhotoshootRepository.PublishedShot;
import com.cymbalvault.studio.domain.SceneRepository;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.Shot.Made;
import com.cymbalvault.studio.domain.Shot.Scenery;
import com.cymbalvault.studio.domain.ShotPlan;
import com.cymbalvault.studio.domain.ShotPlan.Candidate;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import java.time.Clock;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Photoshoots of single cymbals: planning, making, and what the owner says about the result. */
@Service
public class ShootService implements PublishedShoots {

  private final PhotoshootRepository shoots;
  private final SceneRepository scenes;
  private final StudioPhotoRepository photos;
  private final StudioPictures pictures;
  private final CymbalDirectory cymbals;
  private final ScenePainter painter;
  private final Outbox outbox;
  private final Clock clock;

  ShootService(
      PhotoshootRepository shoots,
      SceneRepository scenes,
      StudioPhotoRepository photos,
      StudioPictures pictures,
      CymbalDirectory cymbals,
      ScenePainter painter,
      Outbox outbox,
      Clock clock) {
    this.shoots = shoots;
    this.scenes = scenes;
    this.photos = photos;
    this.pictures = pictures;
    this.cymbals = cymbals;
    this.painter = painter;
    this.outbox = outbox;
    this.clock = clock;
  }

  public ShootView ofCymbal(UUID cymbalId) {
    PhysicalFacts facts = facts(cymbalId);
    List<StudioPhoto> usable = usable(cymbalId);
    Map<UUID, Sight> sights = sights(usable);
    List<Candidate> candidates =
        usable.stream().map(photo -> candidate(photo, sights.get(photo.id()))).toList();
    Map<ShotRole, UUID> plan = ShotPlan.of(candidates);
    Stand stand = Stand.usualFor(facts.type());
    Map<UUID, StudioPhoto> known = new HashMap<>();
    usable.forEach(photo -> known.put(photo.id(), photo));
    return new ShootView(
        new Painter(painter.available(), painter.provider()),
        usable.stream()
            .map(photo ->
                new Photo(
                    photo.id(),
                    photo.view(),
                    pictures.linkToWorkFile(photo.sourceId(), photo.id(), CutOutJob.PREVIEW),
                    Arrays.stream(ShotRole.values())
                        .filter(role -> ShotPlan.suits(role, candidate(photo, null)))
                        .toList(),
                    Angle.of(sights.get(photo.id()))))
            .toList(),
        plan,
        stand,
        ShootStyle.suggestedFor(sights.get(plan.get(ShotRole.PLAYING)), stand),
        shoots.ofCymbal(cymbalId).stream().map(shoot -> view(shoot, known)).toList());
  }

  /** A draft. Nothing is made or paid for yet. */
  @Transactional
  public UUID plan(UUID cymbalId, ShootStyle style, String by) {
    PhysicalFacts facts = facts(cymbalId);
    CymbalReference cymbal = facts.cymbal();
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before adding files");
    }
    List<StudioPhoto> usable = usable(cymbalId);
    Map<UUID, Sight> sights = sights(usable);
    List<Candidate> candidates =
        usable.stream().map(photo -> candidate(photo, sights.get(photo.id()))).toList();
    Photoshoot shoot =
        Photoshoot.plan(
            cymbalId,
            style,
            Stand.usualFor(facts.type()),
            ShotPlan.of(candidates),
            by,
            clock.instant());
    shoots.add(shoot);
    return shoot.id();
  }

  @Transactional
  public void replan(UUID id, Map<ShotRole, UUID> chosen, Stand stand, long expectedVersion) {
    change(
        id,
        expectedVersion,
        shoot -> {
          chosen.forEach((role, photo) -> requireSuitable(shoot.cymbalId(), role, photo));
          shoot.replan(chosen, stand, clock.instant());
        });
  }

  /**
   * @param sceneId an existing room, or null to have a new one painted, which costs money
   */
  @Transactional
  public void start(UUID id, UUID sceneId, long expectedVersion) {
    if (sceneId == null && !painter.available()) {
      throw new RuleViolationException(
          "painter_unavailable",
          "New rooms cannot be painted until an OpenAI key is set up. Choose an existing one");
    }
    change(
        id,
        expectedVersion,
        shoot -> {
          if (sceneId != null
              && scenes.find(sceneId).filter(scene -> scene.style() == shoot.style()).isEmpty()) {
            throw new NotFoundException("scene_not_found", "This room doesn't exist");
          }
          shoot.start(sceneId == null ? UUID.randomUUID() : sceneId);
          outbox.add(SceneJob.TOPIC, id);
        });
  }

  @Transactional
  public void cancel(UUID id, long expectedVersion) {
    change(id, expectedVersion, Photoshoot::cancel);
  }

  /**
   * @param photoId another photo of the same cymbal, or null for the same one
   */
  @Transactional
  public void again(UUID id, ShotRole role, UUID photoId, long expectedVersion) {
    change(
        id,
        expectedVersion,
        shoot -> {
          if (photoId != null) {
            requireSuitable(shoot.cymbalId(), role, photoId);
          }
          outbox.add(ShotJob.TOPIC, shoot.again(role, photoId, clock.instant()).id());
        });
  }

  @Transactional
  public void approve(UUID id, UUID shotId, String by, long expectedVersion) {
    change(id, expectedVersion, shoot -> shoot.approve(shotId, by, clock.instant()));
  }

  @Transactional
  public void reject(UUID id, UUID shotId, String by, long expectedVersion) {
    change(id, expectedVersion, shoot -> shoot.reject(shotId, by, clock.instant()));
  }

  /** In one step, so that visitors never see a mixture of two photoshoots or nothing at all. */
  @Transactional
  public void publish(UUID id, String by, long expectedVersion) {
    change(
        id,
        expectedVersion,
        shoot -> {
          shoot.publish(by, clock.instant());
          shoots.hideOthers(shoot);
        });
  }

  @Transactional
  public void withdraw(UUID id, long expectedVersion) {
    change(id, expectedVersion, Photoshoot::withdraw);
  }

  @Override
  public Map<UUID, List<Shot>> of(Collection<UUID> cymbalIds) {
    return shown(cymbalIds)
        .collect(
            Collectors.groupingBy(
                each -> each.published().cymbalId(),
                LinkedHashMap::new,
                Collectors.mapping(ShootService::shown, Collectors.toList())));
  }

  @Override
  public byte[] file(UUID cymbalId, UUID shotId, File file) {
    Shown found =
        shown(List.of(cymbalId))
            .filter(each -> each.published().shot().id().equals(shotId))
            .filter(each -> has(each.published().shot().made(), file))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    String name =
        switch (file) {
          case LARGE -> ShotJob.large(shotId);
          case SMALL -> ShotJob.small(shotId);
          case STAGE -> ShotJob.stage(shotId);
          case CYMBAL -> ShotJob.cymbal(shotId);
          case MOUNT -> ShotJob.mount(shotId);
        };
    return pictures.readWorkFile(found.sourceId(), found.published().photoId(), name);
  }

  private static boolean has(Made made, File file) {
    return switch (file) {
      case LARGE, SMALL -> true;
      case STAGE, CYMBAL -> made.box() != null;
      case MOUNT -> made.scenery() != null && made.scenery().standVersion() != null;
    };
  }

  private record Shown(PublishedShot published, UUID sourceId) {}

  /** A photo that was removed takes everything along that was made from it. */
  private Stream<Shown> shown(Collection<UUID> cymbalIds) {
    Map<UUID, Optional<UUID>> sources = new HashMap<>();
    return shoots.published(cymbalIds).stream()
        .flatMap(each ->
            sources
                .computeIfAbsent(each.photoId(), this::source)
                .map(source -> new Shown(each, source))
                .stream());
  }

  private Optional<UUID> source(UUID photoId) {
    return photos
        .findById(photoId)
        .flatMap(photo -> pictures.source(photo.sourceId()))
        .map(StudioPictures.Source::mediaId);
  }

  private static Shot shown(Shown each) {
    var shot = each.published().shot();
    var box = shot.made().box();
    return new Shot(
        shot.id(),
        shot.role().name(),
        each.sourceId(),
        box == null ? null : new PublishedShoots.Box(box.x(), box.y(), box.width(), box.height()),
        rim(shot.made().scenery()));
  }

  private static PublishedShoots.Rim rim(Scenery scenery) {
    if (scenery == null) {
      return null;
    }
    return new PublishedShoots.Rim(
        scenery.rimX(),
        scenery.rimY(),
        scenery.rimDiameter(),
        scenery.sight().pose().roundness(),
        scenery.sight().pose().towards(),
        scenery.holeX(),
        scenery.holeY(),
        scenery.standVersion() != null);
  }

  private ShootView.Shoot view(Photoshoot shoot, Map<UUID, StudioPhoto> known) {
    return new ShootView.Shoot(
        shoot.id(),
        shoot.style(),
        shoot.sceneId(),
        shoot.stand(),
        shoot.status(),
        shoot.failure(),
        shoot.live(),
        shoot.createdAt(),
        shoot.createdBy(),
        shoot.approvedAt(),
        shoot.approvedBy(),
        shoot.shots().stream().map(shot -> view(shoot.style(), shot, known)).toList(),
        shoot.version());
  }

  private Picture view(
      ShootStyle style, com.cymbalvault.studio.domain.Shot shot, Map<UUID, StudioPhoto> known) {
    Made made = shot.made();
    Scenery scenery = made == null ? null : made.scenery();
    Function<String, String> link =
        name ->
            made == null
                ? null
                : Optional.ofNullable(
                        known.computeIfAbsent(
                            shot.photoId(), id -> photos.findById(id).orElse(null)))
                    .filter(photo -> pictures.source(photo.sourceId()).isPresent())
                    .map(photo -> pictures.linkToWorkFile(photo.sourceId(), photo.id(), name))
                    .orElse(null);
    return new Picture(
        shot.id(),
        shot.role(),
        shot.number(),
        shot.photoId(),
        shot.status(),
        shot.failure(),
        made == null ? null : made.width(),
        made == null ? null : made.height(),
        made == null ? null : made.stand(),
        made == null ? null : made.box(),
        shot.decidedAt(),
        shot.decidedBy(),
        shot.published(),
        link.apply(ShotJob.large(shot.id())),
        link.apply(ShotJob.small(shot.id())),
        made == null || made.box() == null ? null : link.apply(ShotJob.cymbal(shot.id())),
        scenery,
        scenery == null ? null : Angle.of(scenery.sight()),
        scenery == null || style.suits(scenery.sight().warmth()));
  }

  private void requireSuitable(UUID cymbalId, ShotRole role, UUID photoId) {
    StudioPhoto photo =
        usable(cymbalId).stream()
            .filter(each -> each.id().equals(photoId))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("studio_photo_not_found", "Photo not found"));
    if (!ShotPlan.suits(role, candidate(photo, null))) {
      throw new RuleViolationException(
          "shot_not_shown", "This photo doesn't show what the picture is for");
    }
  }

  private List<StudioPhoto> usable(UUID cymbalId) {
    return photos.findCurrent(cymbalId).stream()
        .filter(StudioPhoto::accepted)
        .filter(photo -> pictures.source(photo.sourceId()).isPresent())
        .toList();
  }

  private Map<UUID, Sight> sights(List<StudioPhoto> of) {
    return photos.sights(of.stream().map(StudioPhoto::id).toList());
  }

  private static Candidate candidate(StudioPhoto photo, Sight sight) {
    var measured = photo.measurements();
    double pixels =
        measured.extent() == null
            ? Math.max(measured.width(), measured.height()) * measured.subjectShare()
            : Math.max(measured.extent().width(), measured.extent().height());
    return new Candidate(photo.id(), photo.view(), measured.roundness(), pixels, sight);
  }

  private PhysicalFacts facts(UUID cymbalId) {
    return Optional.ofNullable(cymbals.physicalFacts(List.of(cymbalId)).get(cymbalId))
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  private void change(UUID id, long expectedVersion, Consumer<Photoshoot> change) {
    Photoshoot shoot =
        shoots
            .find(id)
            .orElseThrow(() -> new NotFoundException("shoot_not_found", "Photoshoot not found"));
    shoot.requireVersion(expectedVersion);
    change.accept(shoot);
    shoots.save(shoot);
  }
}
