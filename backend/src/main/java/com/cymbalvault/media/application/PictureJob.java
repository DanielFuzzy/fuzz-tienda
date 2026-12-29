package com.cymbalvault.media.application;

import com.cymbalvault.media.application.PictureOptimizer.Facts;
import com.cymbalvault.media.application.PictureOptimizer.Rendition;
import com.cymbalvault.media.application.PictureOptimizer.UnusablePictureException;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.media.domain.MediaAssetRepository;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Variant;
import com.cymbalvault.media.domain.VariantFacts;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.OutboxHandler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Makes the optimized versions of an uploaded picture. Doing it twice overwrites them. */
@Component
class PictureJob implements OutboxHandler {

  static final String TOPIC = "media.optimize-picture";

  /**
   * All of a photo of 15 megapixels. Larger ones are shrunk, or they would take too much memory.
   */
  private static final int CODE_PIXELS = 4500;

  private static final Logger log = LoggerFactory.getLogger(PictureJob.class);

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final PictureOptimizer optimizer;
  private final CodeReader codeReader;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  PictureJob(
      MediaAssetRepository assets,
      MediaStore store,
      PictureOptimizer optimizer,
      CodeReader codeReader,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.assets = assets;
    this.store = store;
    this.optimizer = optimizer;
    this.codeReader = codeReader;
    this.events = events;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public void handle(UUID mediaId) {
    Optional<MediaAsset> waiting = waiting(mediaId);
    if (waiting.isEmpty()) {
      return;
    }
    Path original = null;
    try {
      original = Files.createTempFile("cymbal-vault-", ".original");
      store.download(waiting.get().originalKey(), original);
      Facts facts = optimizer.inspect(original);
      boolean turned = waiting.get().orientation().turned();
      Map<Variant, VariantFacts> made = new EnumMap<>(Variant.class);
      for (Variant variant : Variant.values()) {
        Rendition rendition = optimizer.render(original, turned, variant);
        store.put(waiting.get().variantKey(variant), rendition.webp(), "image/webp");
        made.put(
            variant,
            new VariantFacts(rendition.width(), rendition.height(), rendition.webp().length));
      }
      List<String> codes = waiting.get().showsCymbal() ? codesIn(original, turned, mediaId) : null;
      finish(
          mediaId,
          asset ->
              asset.completeProcessing(
                  made, facts.takenOn(), facts.orientation(), codes, clock.instant()));
    } catch (UnusablePictureException exception) {
      finish(mediaId, asset -> asset.failProcessing(exception.getMessage(), clock.instant()));
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } finally {
      deleteQuietly(original);
    }
  }

  /** Null when it failed. A picture is good without it, and the owner can still scan the label. */
  private List<String> codesIn(Path original, boolean turned, UUID mediaId) {
    try {
      return codeReader.read(optimizer.losslessCopy(original, turned, CODE_PIXELS));
    } catch (RuntimeException exception) {
      log.warn("Could not look for QR codes in picture {}", mediaId, exception);
      return null;
    }
  }

  @Override
  public void giveUp(UUID mediaId) {
    finish(
        mediaId,
        asset -> asset.failProcessing("The picture could not be prepared", clock.instant()));
  }

  /**
   * The owner may have edited or removed the picture meanwhile, so the result goes on a fresh copy.
   */
  private void finish(UUID mediaId, Consumer<MediaAsset> outcome) {
    transaction.executeWithoutResult(_ ->
        waiting(mediaId)
            .ifPresent(asset -> {
              outcome.accept(asset);
              assets.save(asset);
              events.publishEventsOf(asset);
            }));
  }

  private Optional<MediaAsset> waiting(UUID mediaId) {
    return assets.findById(mediaId).filter(asset -> asset.status() == MediaStatus.PROCESSING);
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
