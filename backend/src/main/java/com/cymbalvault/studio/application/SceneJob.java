package com.cymbalvault.studio.application;

import com.cymbalvault.media.api.StudioPictures;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.studio.api.ScenePainter;
import com.cymbalvault.studio.api.ScenePainter.Painted;
import com.cymbalvault.studio.api.ScenePainter.PaintingImpossibleException;
import com.cymbalvault.studio.domain.Photoshoot;
import com.cymbalvault.studio.domain.PhotoshootRepository;
import com.cymbalvault.studio.domain.Scene;
import com.cymbalvault.studio.domain.Scene.Origin;
import com.cymbalvault.studio.domain.ScenePrompt;
import com.cymbalvault.studio.domain.SceneRepository;
import com.cymbalvault.studio.domain.ShootStatus;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Makes sure that a photoshoot has its room, and then has its pictures made. */
@Component
class SceneJob implements OutboxHandler {

  static final String TOPIC = "studio.scene";

  private static final int LARGEST = 2400;
  private static final Logger log = LoggerFactory.getLogger(SceneJob.class);

  private final PhotoshootRepository shoots;
  private final SceneRepository scenes;
  private final StudioPictures pictures;
  private final ScenePainter painter;
  private final Outbox outbox;
  private final TransactionTemplate transaction;
  private final Clock clock;

  SceneJob(
      PhotoshootRepository shoots,
      SceneRepository scenes,
      StudioPictures pictures,
      ScenePainter painter,
      Outbox outbox,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.shoots = shoots;
    this.scenes = scenes;
    this.pictures = pictures;
    this.painter = painter;
    this.outbox = outbox;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.WAITING;
  }

  @Override
  public void handle(UUID shootId) {
    Optional<Photoshoot> waiting = waiting(shootId);
    if (waiting.isEmpty()) {
      return;
    }
    Photoshoot shoot = waiting.get();
    try {
      // The id was chosen before, so a second attempt finds what the first one has paid for.
      if (scenes.find(shoot.sceneId()).isEmpty()) {
        paint(shoot);
      }
    } catch (PaintingImpossibleException exception) {
      change(shootId, failed -> failed.fail(exception.getMessage()));
      return;
    } catch (DomainException exception) {
      log.warn(
          "The painted room of photoshoot {} is unusable: {}", shootId, exception.getMessage());
      change(shootId, failed -> failed.fail("The painted room could not be used. Try again"));
      return;
    }
    change(
        shootId, ready -> ready.sceneReady().forEach(shot -> outbox.add(ShotJob.TOPIC, shot.id())));
  }

  private void paint(Photoshoot shoot) {
    String prompt = ScenePrompt.of(shoot.style());
    Painted painted = painter.paint(prompt);
    byte[] png = pictures.prepare(painted.picture(), LARGEST);
    pictures.keepSharedFile(shoot.sceneId(), png);
    scenes.add(
        new Scene(
            shoot.sceneId(),
            shoot.style(),
            Origin.GENERATED,
            painter.provider(),
            painted.model(),
            painted.generationId(),
            ScenePrompt.VERSION,
            prompt,
            Checksum.of(png),
            clock.instant(),
            shoot.createdBy()));
    log.info(
        "{} painted room {} with {}, tokens: {}",
        painter.provider(),
        shoot.sceneId(),
        painted.model(),
        painted.tokens());
  }

  @Override
  public void giveUp(UUID shootId) {
    change(shootId, shoot -> shoot.fail("The room could not be painted. Try again later"));
  }

  private void change(UUID shootId, Consumer<Photoshoot> outcome) {
    transaction.executeWithoutResult(_ ->
        waiting(shootId)
            .ifPresent(shoot -> {
              outcome.accept(shoot);
              shoots.save(shoot);
            }));
  }

  private Optional<Photoshoot> waiting(UUID shootId) {
    return shoots.find(shootId).filter(shoot -> shoot.status() == ShootStatus.QUEUED);
  }
}
