package com.cymbalvault.media.application;

import com.cymbalvault.media.api.OrientationJudge;
import com.cymbalvault.media.api.OrientationJudge.Judgement;
import com.cymbalvault.media.application.PictureOptimizer.UnusablePictureException;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Finds out which way up a photo belongs, and then has it prepared. Every photo is judged by
 * itself. Without an answer it is prepared as it is, and the owner is asked to look at it.
 */
@Component
class OrientationJob implements OutboxHandler {

  static final String TOPIC = "media.orient-photo";

  /** To be raised when the question or the comparison changes. */
  static final int METHOD = 1;

  /** Small engraved writing has to stay legible. */
  private static final int PIXELS = 1600;

  private static final Logger log = LoggerFactory.getLogger(OrientationJob.class);

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final PictureOptimizer optimizer;
  private final OrientationJudge judge;
  private final Outbox outbox;
  private final TransactionTemplate transaction;

  OrientationJob(
      MediaAssetRepository assets,
      MediaStore store,
      PictureOptimizer optimizer,
      OrientationJudge judge,
      Outbox outbox,
      PlatformTransactionManager transactions) {
    this.assets = assets;
    this.store = store;
    this.optimizer = optimizer;
    this.judge = judge;
    this.outbox = outbox;
    this.transaction = new TransactionTemplate(transactions);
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
  public void handle(UUID mediaId) {
    Optional<MediaAsset> waiting = waiting(mediaId);
    if (waiting.isEmpty()) {
      return;
    }
    finish(mediaId, judge(waiting.get()));
  }

  @Override
  public void giveUp(UUID mediaId) {
    finish(mediaId, new Judgement(null, null));
  }

  private Judgement judge(MediaAsset photo) {
    byte[] asItIs;
    byte[] halfTurned;
    Path original = null;
    try {
      original = Files.createTempFile("cymbal-vault-", ".original");
      store.download(photo.originalKey(), original);
      optimizer.inspect(original);
      asItIs = optimizer.jpegCopy(original, false, PIXELS);
      halfTurned = optimizer.jpegCopy(original, true, PIXELS);
    } catch (UnusablePictureException _) {
      // The preparation finds the same and tells the owner.
      return new Judgement(null, null);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } finally {
      deleteQuietly(original);
    }
    try {
      return judge.judge(asItIs, halfTurned);
    } catch (RuntimeException exception) {
      // Nobody should have to wait for this. Turning it by hand is quick.
      log.warn("Could not tell which way up photo {} belongs", photo.id(), exception);
      return new Judgement(null, null);
    }
  }

  private void finish(UUID mediaId, Judgement found) {
    transaction.executeWithoutResult(_ ->
        waiting(mediaId)
            .ifPresent(photo -> {
              photo.judgeOrientation(found.turned(), found.certainty(), METHOD);
              assets.save(photo);
              outbox.add(PictureJob.TOPIC, mediaId);
            }));
  }

  private Optional<MediaAsset> waiting(UUID mediaId) {
    return assets.findById(mediaId).filter(MediaAsset::needsOrientation);
  }

  private static void deleteQuietly(Path file) {
    try {
      if (file != null) {
        Files.deleteIfExists(file);
      }
    } catch (IOException _) {
      // The system clears its temporary folder.
    }
  }
}
