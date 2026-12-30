package com.cymbalvault.studio.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.media.api.StudioPictures.Source;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.StudioPhotoView.Choice;
import com.cymbalvault.studio.application.StudioPhotoView.MadePicture;
import com.cymbalvault.studio.domain.Background;
import com.cymbalvault.studio.domain.BackgroundRepository;
import com.cymbalvault.studio.domain.Composition;
import com.cymbalvault.studio.domain.Concern;
import com.cymbalvault.studio.domain.Logo;
import com.cymbalvault.studio.domain.LogoRepository;
import com.cymbalvault.studio.domain.Measurements.Extent;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.StudioStatus;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Subject;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chooses photos of one cymbal, has them cut out, and keeps what the owner says about them. */
@Service
public class StudioService {

  private static final String HI_HAT = "HI_HAT";
  private static final int MOST_EARLIER = 12;

  private final StudioPhotoRepository photos;
  private final BackgroundRepository backgrounds;
  private final LogoRepository logos;
  private final StudioPictures pictures;
  private final CymbalDirectory cymbals;
  private final CymbalCutter cutter;
  private final Outbox outbox;
  private final Clock clock;

  StudioService(
      StudioPhotoRepository photos,
      BackgroundRepository backgrounds,
      LogoRepository logos,
      StudioPictures pictures,
      CymbalDirectory cymbals,
      CymbalCutter cutter,
      Outbox outbox,
      Clock clock) {
    this.photos = photos;
    this.backgrounds = backgrounds;
    this.logos = logos;
    this.pictures = pictures;
    this.cymbals = cymbals;
    this.cutter = cutter;
    this.outbox = outbox;
    this.clock = clock;
  }

  public boolean available() {
    return cutter.available();
  }

  /**
   * Photos that are already on their way are left alone.
   *
   * @param pair whether each photo shows both hi-hats, one partly behind the other
   */
  @Transactional
  public void start(UUID cymbalId, List<UUID> mediaIds, boolean pair) {
    if (!cutter.available()) {
      throw new RuleViolationException("studio_unavailable", "Cutting out is not set up");
    }
    CymbalReference cymbal =
        cymbals
            .find(cymbalId)
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    if (cymbal.archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before adding files");
    }
    if (pair && !HI_HAT.equals(facts(cymbalId).type())) {
      throw new RuleViolationException(
          "studio_no_hi_hat", "Only hi-hats are photographed as a pair");
    }
    for (UUID mediaId : mediaIds) {
      Source source =
          pictures
              .source(mediaId)
              .filter(found -> found.cymbalId().equals(cymbalId))
              .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
      StudioPhoto photo = StudioPhoto.start(cymbalId, source.mediaId(), pair, clock.instant());
      if (photos.add(photo)) {
        outbox.add(CutOutJob.TOPIC, photo.id());
      }
    }
  }

  /**
   * Starts with the main photo of a cymbal, unless it was ever worked on or the owner has already
   * confirmed another front.
   */
  @Transactional
  public void startAutomatically(UUID cymbalId) {
    if (!cutter.available()
        || cymbals.find(cymbalId).filter(cymbal -> !cymbal.archived()).isEmpty()
        || photos.findCurrent(cymbalId).stream()
            .anyMatch(photo -> !photo.automatic() && photo.showsTheFront())) {
      return;
    }
    pictures
        .mainPhoto(cymbalId)
        .filter(source -> !photos.known(source.mediaId()))
        .ifPresent(source -> {
          StudioPhoto photo =
              StudioPhoto.startAutomatically(cymbalId, source.mediaId(), clock.instant());
          if (photos.add(photo)) {
            outbox.add(CutOutJob.TOPIC, photo.id());
          }
        });
  }

  /**
   * Cuts a photo out again that was turned since. Finished pictures that joined the cymbal stay.
   * Does nothing for photos that nobody has worked on.
   */
  @Transactional
  public void startAgain(UUID cymbalId, UUID mediaId) {
    boolean possible =
        cutter.available()
            && cymbals.find(cymbalId).filter(cymbal -> !cymbal.archived()).isPresent();
    photos.findCurrent(cymbalId).stream()
        .filter(photo -> photo.sourceId().equals(mediaId))
        .toList()
        .forEach(old -> {
          boolean front = old.automatic() || old.showsTheFront();
          old.outdate();
          photos.save(old);
          StudioPhoto again =
              front
                  ? StudioPhoto.startAutomatically(cymbalId, mediaId, clock.instant())
                  : StudioPhoto.start(
                      cymbalId,
                      mediaId,
                      old.profile() == Profile.HI_HAT_PAIR_OVERLAPPED,
                      clock.instant());
          if (possible && photos.add(again)) {
            outbox.add(CutOutJob.TOPIC, again.id());
          }
        });
  }

  /** Joins the transaction that stores the cut-out. Does nothing for photos the owner chose. */
  void acceptByItself(StudioPhoto photo) {
    Extent extent = photo.measurements() == null ? null : photo.measurements().extent();
    boolean perhapsAPair =
        (extent == null || extent.leftOut() == null)
            && HI_HAT.equals(facts(photo.cymbalId()).type());
    if (!perhapsAPair && photo.acceptByItself()) {
      follow(photo);
    }
  }

  /** The finished picture follows at once if there is a background for it. */
  @Transactional
  public void accept(UUID photoId, StudioView view, long expectedVersion) {
    StudioPhoto photo = load(photoId);
    photo.requireVersion(expectedVersion);
    photo.accept(view);
    follow(photo);
    photos.save(photo);
  }

  private void follow(StudioPhoto photo) {
    Subject subject = subject(photo);
    outbox.add(FaceJob.TOPIC, photo.id());
    if (photo.canBeMeasured()) {
      outbox.add(SightJob.TOPIC, photo.id());
    }
    if (backgrounds.all().stream().anyMatch(each -> each.holds(subject))) {
      photo.compose(composition(photo, null));
      outbox.add(ComposeJob.TOPIC, photo.id());
    }
  }

  /**
   * Makes a picture from the cut-out that is already there, with new small differences.
   *
   * @param backgroundId the background to use, or null to have one chosen by chance
   */
  @Transactional
  public void compose(UUID photoId, UUID backgroundId) {
    StudioPhoto photo = load(photoId);
    photo.requireReviewed();
    photo.compose(composition(photo, backgroundId));
    photos.save(photo);
    outbox.add(ComposeJob.TOPIC, photoId);
  }

  /** Makes an earlier picture again, exactly as it was. */
  @Transactional
  public void restore(UUID photoId, UUID compositionId) {
    StudioPhoto photo = load(photoId);
    Composition earlier =
        photos
            .findComposition(compositionId)
            .filter(found -> found.photoId().equals(photoId))
            .orElseThrow(() -> new NotFoundException("picture_not_found", "Picture not found"));
    photo.compose(earlier);
    photos.save(photo);
    outbox.add(ComposeJob.TOPIC, photoId);
  }

  private Composition composition(StudioPhoto photo, UUID wanted) {
    Subject subject = subject(photo);
    List<Background> all = backgrounds.all();
    // Fits into every number of a browser, unlike a long.
    long seed = ThreadLocalRandom.current().nextInt();
    Background background =
        (wanted == null
                ? Background.choose(all, subject, lastBackground(photo), seed)
                : all.stream()
                    .filter(each -> each.id().equals(wanted) && each.holds(subject))
                    .findFirst())
            .orElseThrow(
                () -> new RuleViolationException("studio_no_background", missing(all, subject)));
    Composition made =
        new Composition(
            UUID.randomUUID(),
            photo.id(),
            background.id(),
            logos.current().map(Logo::id),
            background.layout(subject, seed),
            seed,
            background.trueToSize(subject),
            clock.instant());
    photos.add(made);
    return made;
  }

  private static String missing(List<Background> all, Subject subject) {
    return all.stream().anyMatch(each -> each.suits(subject.profile(), subject.view()))
        ? "This cymbal is too large for the chosen background. Set the background up with more room"
        : "There is no background for this kind of photo. Add one, or switch one on";
  }

  /** That of this photo, or else of the latest picture of the same kind of this cymbal. */
  private UUID lastBackground(StudioPhoto photo) {
    List<Composition> made = photos.findCompositions(photo.cymbalId());
    Set<UUID> alike =
        photos.findCurrent(photo.cymbalId()).stream()
            .filter(other -> other.profile() == photo.profile())
            .map(StudioPhoto::id)
            .collect(Collectors.toSet());
    return made.stream()
        .filter(each -> each.photoId().equals(photo.id()))
        .findFirst()
        .or(() -> made.stream().filter(each -> alike.contains(each.photoId())).findFirst())
        .map(Composition::backgroundId)
        .orElse(null);
  }

  private Subject subject(StudioPhoto photo) {
    return photo.subject(facts(photo.cymbalId()).diameterInches());
  }

  private PhysicalFacts facts(UUID cymbalId) {
    return Optional.ofNullable(cymbals.physicalFacts(List.of(cymbalId)).get(cymbalId))
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  /**
   * Adds the finished picture to those of the cymbal. Its id was chosen when it was made, so a
   * second attempt after a failure adds nothing twice.
   */
  @Transactional
  public void approve(UUID photoId, long expectedVersion) {
    change(
        photoId,
        photo -> {
          photo.requireVersion(expectedVersion);
          photo.approve();
          Source source =
              pictures
                  .source(photo.sourceId())
                  .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
          pictures.add(
              photo.resultId(),
              source.mediaId(),
              studioName(source.fileName()),
              pictures.readWorkFile(
                  source.mediaId(), photoId, ComposeJob.fileOf(photo.resultId())));
        });
  }

  private static String studioName(String fileName) {
    int dot = fileName.lastIndexOf('.');
    String name = dot > 0 ? fileName.substring(0, dot) : fileName;
    return name.substring(0, Math.min(name.length(), 200)) + "-studio.png";
  }

  @Transactional
  public void reject(UUID photoId) {
    change(photoId, StudioPhoto::reject);
  }

  @Transactional
  public void retry(UUID photoId) {
    change(photoId, StudioPhoto::retry);
    outbox.add(CutOutJob.TOPIC, photoId);
  }

  /** Photos whose source was removed are left out. */
  public List<StudioPhotoView> ofCymbal(UUID cymbalId) {
    List<StudioPhoto> all = photos.findCurrent(cymbalId);
    if (all.isEmpty()) {
      return List.of();
    }
    List<Background> scenes = backgrounds.all();
    List<Composition> made = photos.findCompositions(cymbalId);
    BigDecimal diameter = facts(cymbalId).diameterInches();
    return all.stream()
        .flatMap(photo ->
            pictures
                .source(photo.sourceId())
                .map(source -> view(photo, source, all, scenes, made, diameter))
                .stream())
        .toList();
  }

  private StudioPhotoView view(
      StudioPhoto photo,
      Source source,
      List<StudioPhoto> all,
      List<Background> scenes,
      List<Composition> made,
      BigDecimal diameter) {
    boolean measured = photo.measurements() != null;
    boolean finished =
        photo.status() == StudioStatus.COMPOSED || photo.status() == StudioStatus.READY;
    Optional<Subject> subject =
        measured && photo.status() != StudioStatus.NEEDS_REVIEW
            ? Optional.of(photo.subject(diameter))
            : Optional.empty();
    List<Choice> choices =
        subject.stream()
            .flatMap(found -> scenes.stream().filter(scene -> scene.holds(found)))
            .map(scene -> new Choice(scene.id(), scene.settings().name()))
            .toList();
    List<Composition> own =
        made.stream().filter(each -> each.photoId().equals(photo.id())).toList();
    return new StudioPhotoView(
        photo.id(),
        photo.sourceId(),
        source.fileName(),
        photo.status(),
        photo.automatic(),
        photo.profile(),
        photo.view(),
        measured ? photo.profile().views() : List.of(),
        measured ? concerns(photo, all) : Set.of(),
        photo.failure(),
        measured ? pictures.linkToWorkFile(photo.sourceId(), photo.id(), CutOutJob.PREVIEW) : null,
        choices,
        choices.isEmpty() ? subject.map(found -> missing(scenes, found)).orElse(null) : null,
        own.stream()
            .filter(each -> finished && each.id().equals(photo.resultId()))
            .findFirst()
            .map(each -> made(photo, each, scenes))
            .orElse(null),
        own.stream()
            .filter(each -> !each.id().equals(photo.resultId()))
            .limit(MOST_EARLIER)
            .map(each -> made(photo, each, scenes))
            .toList(),
        photo.version());
  }

  private MadePicture made(StudioPhoto photo, Composition each, List<Background> scenes) {
    Background scene =
        scenes.stream()
            .filter(found -> found.id().equals(each.backgroundId()))
            .findFirst()
            .orElseThrow();
    return new MadePicture(
        each.id(),
        pictures.linkToWorkFile(photo.sourceId(), photo.id(), ComposeJob.fileOf(each.id())),
        scene.id(),
        scene.settings().name(),
        pictures.linkToSharedFile(scene.fileId()),
        each.layout(),
        each.seed(),
        each.trueToSize(),
        each.createdAt());
  }

  private static Set<Concern> concerns(StudioPhoto photo, List<StudioPhoto> all) {
    Set<Concern> concerns = EnumSet.noneOf(Concern.class);
    concerns.addAll(photo.measurements().concerns());
    boolean similar =
        all.stream()
            .filter(other -> !other.id().equals(photo.id()) && other.measurements() != null)
            .anyMatch(other -> photo.measurements().looksLike(other.measurements()));
    if (similar) {
      concerns.add(Concern.SIMILAR_PHOTO);
    }
    return concerns;
  }

  private void change(UUID photoId, Consumer<StudioPhoto> change) {
    StudioPhoto photo = load(photoId);
    change.accept(photo);
    photos.save(photo);
  }

  private StudioPhoto load(UUID photoId) {
    return photos
        .findById(photoId)
        .orElseThrow(() -> new NotFoundException("studio_photo_not_found", "Photo not found"));
  }
}
