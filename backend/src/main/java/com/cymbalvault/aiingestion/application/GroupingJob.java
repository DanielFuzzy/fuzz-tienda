package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SourceFile;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SuggestedGroup;
import com.cymbalvault.aiingestion.domain.BatchStatus;
import com.cymbalvault.aiingestion.domain.PhotoBatch;
import com.cymbalvault.aiingestion.domain.PhotoBatchRepository;
import com.cymbalvault.aiingestion.domain.PhotoGroup;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.Content;
import com.cymbalvault.media.api.MediaIntake.IntakeFile;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.shared.application.OutboxHandler;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Asks the analyst which photos belong together. The answer waits for the owner. */
@Component
class GroupingJob implements OutboxHandler {

  static final String TOPIC = "aiingestion.group";

  private final PhotoBatchRepository batches;
  private final MediaIntake intake;
  private final CymbalAnalyst analyst;
  private final BatchService service;
  private final TransactionTemplate transaction;

  GroupingJob(
      PhotoBatchRepository batches,
      MediaIntake intake,
      CymbalAnalyst analyst,
      BatchService service,
      PlatformTransactionManager transactions) {
    this.batches = batches;
    this.intake = intake;
    this.analyst = analyst;
    this.service = service;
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
  public void handle(UUID batchId) {
    Optional<PhotoBatch> waiting = waiting(batchId);
    if (waiting.isEmpty()) {
      return;
    }
    List<IntakeFile> files =
        intake.files(batchId).stream().filter(file -> file.state() == State.USABLE).toList();
    try {
      List<SourceFile> photos =
          files.stream()
              .map(file -> {
                Content content = intake.read(file.mediaId());
                return new SourceFile(
                    file.fileName(), false, content.contentType(), content.bytes());
              })
              .toList();
      List<PhotoGroup> found =
          check(analyst.group(photos, waiting.get().note(), waiting.get().language()), files);
      finish(batchId, batch -> take(batch, found));
    } catch (AnalysisImpossibleException exception) {
      finish(batchId, batch -> batch.failGrouping(exception.getMessage()));
    }
  }

  @Override
  public void giveUp(UUID batchId) {
    finish(
        batchId,
        batch -> batch.failGrouping(analyst.name() + " could not be reached. Try again later"));
  }

  private void take(PhotoBatch batch, List<PhotoGroup> found) {
    if (!batch.isAutomatic()) {
      batch.suggest(found, analyst.name());
    } else if (found.isEmpty()) {
      batch.failGrouping("No cymbal was found in these photos");
    } else {
      batch.suggest(found, analyst.name());
      batch.accept();
      service.startDrafts(batch, true, batch.language());
    }
  }

  /** Drops numbers of photos that do not exist or were used before, and what exceeds the limits. */
  private static List<PhotoGroup> check(List<SuggestedGroup> suggested, List<IntakeFile> files) {
    List<PhotoGroup> groups = new ArrayList<>();
    Set<Integer> seen = new HashSet<>();
    for (SuggestedGroup each : suggested) {
      List<UUID> photos =
          each.files().stream()
              .filter(number -> number >= 1 && number <= files.size() && seen.add(number))
              .limit(PhotoBatch.MAX_PHOTOS_OF_ONE)
              .map(number -> files.get(number - 1).mediaId())
              .toList();
      if (!photos.isEmpty() && groups.size() < PhotoBatch.MAX_CYMBALS) {
        groups.add(new PhotoGroup(UUID.randomUUID(), photos, each.confidence(), each.evidence()));
      }
    }
    return groups;
  }

  private void finish(UUID batchId, Consumer<PhotoBatch> outcome) {
    transaction.executeWithoutResult(_ ->
        waiting(batchId)
            .ifPresent(batch -> {
              outcome.accept(batch);
              batches.save(batch);
            }));
  }

  /** The owner may have discarded it meanwhile. */
  private Optional<PhotoBatch> waiting(UUID batchId) {
    return batches.findById(batchId).filter(batch -> batch.status() == BatchStatus.GROUPING);
  }
}
