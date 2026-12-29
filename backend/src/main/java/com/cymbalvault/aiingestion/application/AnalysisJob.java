package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.Analysis;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.AnalysisImpossibleException;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Correction;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Material;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SourceFile;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Suggestion;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.Proposal;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.Content;
import com.cymbalvault.media.api.MediaIntake.IntakeFile;
import com.cymbalvault.media.api.MediaIntake.Purpose;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.OutboxHandler;
import java.time.Clock;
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

/** Asks the analyst and stores what it suggests for review. It never touches the collection. */
@Component
class AnalysisJob implements OutboxHandler {

  static final String TOPIC = "aiingestion.analyze";

  private static final int MAX_PROPOSALS = 60;

  private final IngestionSessionRepository sessions;
  private final BatchDrafts drafts;
  private final MediaIntake intake;
  private final CymbalAnalyst analyst;
  private final WeightSearch weights;
  private final DomainEventPublisher events;
  private final TransactionTemplate transaction;
  private final Clock clock;

  AnalysisJob(
      IngestionSessionRepository sessions,
      BatchDrafts drafts,
      MediaIntake intake,
      CymbalAnalyst analyst,
      WeightSearch weights,
      DomainEventPublisher events,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.sessions = sessions;
    this.drafts = drafts;
    this.intake = intake;
    this.analyst = analyst;
    this.weights = weights;
    this.events = events;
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
  public void handle(UUID sessionId) {
    Optional<IngestionSession> waiting = waiting(sessionId);
    if (waiting.isEmpty()) {
      return;
    }
    IngestionSession session = waiting.get();
    List<IntakeFile> all = intake.files(sessionId);
    // From an email, or just turned by the owner. The last one that is ready starts this again.
    if (all.stream().anyMatch(file -> file.state() == State.PREPARING)) {
      return;
    }
    List<IntakeFile> files = all.stream().filter(file -> file.state() == State.USABLE).toList();
    String uploadNote = drafts.noteAbout(sessionId).orElse(null);
    try {
      List<SourceFile> sources =
          files.stream()
              .map(file -> {
                Content content = intake.read(file.mediaId());
                return new SourceFile(
                    file.fileName(),
                    file.purpose() == Purpose.EVIDENCE,
                    content.contentType(),
                    content.bytes());
              })
              .toList();
      Analysis analysis =
          analyst.analyze(
              new Material(
                  session.sourceText(),
                  uploadNote,
                  sources,
                  correctionOf(session),
                  session.language()));
      List<Proposal> found =
          check(
              analysis.suggestions(),
              files,
              session.sourceText() != null || uploadNote != null || session.note() != null);
      finish(
          sessionId,
          current -> {
            current.completeAnalysis(found, analyst.name(), clock.instant());
            if (analysis.mainPhoto() >= 1 && analysis.mainPhoto() <= files.size()) {
              intake.suggestCover(sessionId, files.get(analysis.mainPhoto() - 1).mediaId());
            }
            if (current.proposed(ProposedField.WEIGHT_GRAMS) == null) {
              weights.prepare(current::proposed);
            }
          });
    } catch (AnalysisImpossibleException exception) {
      finish(sessionId, current -> current.failAnalysis(exception.getMessage()));
    }
  }

  @Override
  public void giveUp(UUID sessionId) {
    finish(
        sessionId,
        session -> session.failAnalysis(analyst.name() + " could not be reached. Try again later"));
  }

  private static Correction correctionOf(IngestionSession session) {
    return session.note() == null ? null : new Correction(session.note(), session.proposals());
  }

  /** Drops nonsense, repetitions and anything that names no real source. */
  private static List<Proposal> check(
      List<Suggestion> suggestions, List<IntakeFile> files, boolean hasText) {
    List<Proposal> found = new ArrayList<>();
    Set<List<Object>> seen = new HashSet<>();
    for (Suggestion each : suggestions) {
      boolean fromText = each.file() == 0 && hasText;
      boolean fromFile = each.file() >= 1 && each.file() <= files.size();
      if (!fromText && !fromFile) {
        continue;
      }
      UUID mediaId = fromFile ? files.get(each.file() - 1).mediaId() : null;
      Proposal.of(each.field(), each.value(), each.confidence(), mediaId, each.evidence())
          .filter(proposal -> seen.add(List.of(proposal.field(), proposal.value())))
          .ifPresent(found::add);
    }
    return found.stream().limit(MAX_PROPOSALS).toList();
  }

  /** The owner may have confirmed or discarded meanwhile. Then the result is no longer needed. */
  private void finish(UUID sessionId, Consumer<IngestionSession> outcome) {
    transaction.executeWithoutResult(_ ->
        waiting(sessionId)
            .ifPresent(session -> {
              outcome.accept(session);
              sessions.save(session);
              events.publishEventsOf(session);
            }));
  }

  private Optional<IngestionSession> waiting(UUID sessionId) {
    return sessions
        .findById(sessionId)
        .filter(session -> session.status() == SessionStatus.ANALYZING);
  }
}
