package com.cymbalvault.studio.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.studio.application.PictureComposer.ComposingImpossibleException;
import com.cymbalvault.studio.application.ShotComposer.Result;
import com.cymbalvault.studio.application.ShotComposer.Task;
import com.cymbalvault.studio.domain.Measurements.Extent;
import com.cymbalvault.studio.domain.Photoshoot;
import com.cymbalvault.studio.domain.PhotoshootRepository;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.Shot;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.ShotStatus;
import com.cymbalvault.studio.domain.Stage;
import com.cymbalvault.studio.domain.Stand;
import com.cymbalvault.studio.domain.StudioPhoto;
import com.cymbalvault.studio.domain.StudioPhotoRepository;
import com.cymbalvault.studio.domain.Subject;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Makes one picture of a photoshoot and leaves it for the owner. Never publishes anything. */
@Component
class ShotJob implements OutboxHandler {

  static final String TOPIC = "studio.shot";

  private static final String PNG = "image/png";
  private static final String WEBP = "image/webp";

  private final PhotoshootRepository shoots;
  private final StudioPhotoRepository photos;
  private final SceneService scenes;
  private final StudioPictures pictures;
  private final CymbalDirectory cymbals;
  private final ShotComposer composer;
  private final TransactionTemplate transaction;

  ShotJob(
      PhotoshootRepository shoots,
      StudioPhotoRepository photos,
      SceneService scenes,
      StudioPictures pictures,
      CymbalDirectory cymbals,
      ShotComposer composer,
      PlatformTransactionManager transactions) {
    this.shoots = shoots;
    this.photos = photos;
    this.scenes = scenes;
    this.pictures = pictures;
    this.cymbals = cymbals;
    this.composer = composer;
    this.transaction = new TransactionTemplate(transactions);
  }

  /** The files of a picture. Their names contain its id, so versions never replace each other. */
  static String large(UUID shotId) {
    return "shoot-" + shotId + ".webp";
  }

  static String small(UUID shotId) {
    return "shoot-" + shotId + "-small.webp";
  }

  static String stage(UUID shotId) {
    return "shoot-" + shotId + "-stage.webp";
  }

  static String cymbal(UUID shotId) {
    return "shoot-" + shotId + "-cymbal.webp";
  }

  static String mount(UUID shotId) {
    return "shoot-" + shotId + "-mount.webp";
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.HEAVY;
  }

  @Override
  public void handle(UUID shotId) {
    Optional<Photoshoot> found = shoots.findByShot(shotId);
    Optional<Shot> waiting = found.flatMap(shoot -> waiting(shoot, shotId));
    if (waiting.isEmpty()) {
      return;
    }
    Photoshoot shoot = found.get();
    Shot shot = waiting.get();
    try {
      StudioPhoto photo =
          photos
              .findById(shot.photoId())
              .filter(StudioPhoto::accepted)
              .orElseThrow(
                  () -> new NotFoundException("studio_photo_not_found", "Photo not found"));
      Result made = composer.compose(task(shoot, shot, photo));
      UUID source = photo.sourceId();
      pictures.keepWorkFile(source, photo.id(), "shoot-" + shotId + ".png", made.picture(), PNG);
      keep(source, photo.id(), large(shotId), made.picture());
      keep(source, photo.id(), small(shotId), made.small());
      if (made.room() != null) {
        keep(source, photo.id(), stage(shotId), made.room());
        keep(source, photo.id(), cymbal(shotId), made.cymbal());
      }
      if (made.mount() != null) {
        keep(source, photo.id(), mount(shotId), made.mount());
      }
      finish(shotId, done -> done.finished(shotId, made.facts()));
    } catch (ComposingImpossibleException exception) {
      finish(shotId, failed -> failed.failed(shotId, exception.getMessage()));
    } catch (NotFoundException _) {
      finish(
          shotId,
          failed -> failed.failed(shotId, "The photo or its outline is not there any more"));
    }
  }

  private void keep(UUID source, UUID photo, String name, byte[] png) {
    pictures.keepWorkFile(source, photo, name, pictures.webp(png), WEBP);
  }

  private Task task(Photoshoot shoot, Shot shot, StudioPhoto photo) {
    PhysicalFacts facts =
        Optional.ofNullable(cymbals.physicalFacts(List.of(shoot.cymbalId())).get(shoot.cymbalId()))
            .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
    Subject subject = photo.subject(facts.diameterInches());
    boolean closeUp = shot.role() == ShotRole.DETAIL;
    Extent extent = photo.measurements().extent();
    return new Task(
        pictures.workingPicture(photo.sourceId(), CutOutJob.WORKING_SIZE),
        pictures.readWorkFile(photo.sourceId(), photo.id(), CutOutJob.MASK),
        scenes.read(shoot.sceneId()),
        closeUp
            ? null
            : shot.role() == ShotRole.PLAYING ? Stage.forPlaying(subject) : Stage.of(subject),
        closeUp && photo.view().whole(),
        extent == null ? null : extent.rimDiameter(),
        Stage.inches(subject),
        stands(shot, photo) ? shoot.stand() : Stand.NONE,
        shoot.style() == ShootStyle.CLEAN_STUDIO,
        scenes.mayBeTurned(shoot.sceneId()));
  }

  /** Nobody mounts a cymbal upside down, and two that lie on each other hang on nothing. */
  private static boolean stands(Shot shot, StudioPhoto photo) {
    return photo.profile() == Profile.SINGLE_CYMBAL
        && shot.role() != ShotRole.REVERSE
        && shot.role() != ShotRole.DETAIL;
  }

  @Override
  public void giveUp(UUID shotId) {
    finish(shotId, shoot -> shoot.failed(shotId, "The picture could not be made. Try again later"));
  }

  /** Decisions of the owner about other pictures can come in between, and must not be lost. */
  private void finish(UUID shotId, Consumer<Photoshoot> outcome) {
    for (int attempt = 1; ; attempt++) {
      try {
        transaction.executeWithoutResult(_ ->
            shoots
                .findByShot(shotId)
                .filter(shoot -> waiting(shoot, shotId).isPresent())
                .ifPresent(shoot -> {
                  outcome.accept(shoot);
                  shoots.save(shoot);
                }));
        return;
      } catch (OptimisticLockingFailureException exception) {
        if (attempt == 3) {
          throw exception;
        }
      }
    }
  }

  private static Optional<Shot> waiting(Photoshoot shoot, UUID shotId) {
    return shoot.shot(shotId).filter(shot -> shot.status() == ShotStatus.GENERATING);
  }
}
