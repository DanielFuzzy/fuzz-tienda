package com.cymbalvault.media.application;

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
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Makes the optimized versions of an uploaded picture. Doing it twice overwrites them. */
@Component
class PictureJob implements OutboxHandler {

  static final String TOPIC = "media.optimize-picture";

  private final MediaAssetRepository assets;
  private final MediaStore store;
  private final PictureOptimizer optimizer;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  PictureJob(
      MediaAssetRepository assets,
      MediaStore store,
      PictureOptimizer optimizer,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.assets = assets;
    this.store = store;
    this.optimizer = optimizer;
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
      LocalDate takenOn = optimizer.inspect(original);
      Map<Variant, VariantFacts> made = new EnumMap<>(Variant.class);
      for (Variant variant : Variant.values()) {
        Rendition rendition = optimizer.render(original, variant);
        store.put(waiting.get().variantKey(variant), rendition.webp(), "image/webp");
        made.put(
            variant,
            new VariantFacts(rendition.width(), rendition.height(), rendition.webp().length));
      }
      finish(mediaId, asset -> asset.completeProcessing(made, takenOn, clock.instant()));
    } catch (UnusablePictureException exception) {
      finish(mediaId, asset -> asset.failProcessing(exception.getMessage(), clock.instant()));
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } finally {
      deleteQuietly(original);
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
