package com.cymbalvault.aiingestion.application;

import com.cymbalvault.acquisition.api.AcquisitionRecording;
import com.cymbalvault.acquisition.api.CymbalDeliveries;
import com.cymbalvault.acquisition.api.CymbalDeliveries.News;
import com.cymbalvault.aiingestion.application.IngestionViews.Analyst;
import com.cymbalvault.aiingestion.application.IngestionViews.Confirmed;
import com.cymbalvault.aiingestion.application.IngestionViews.DraftView;
import com.cymbalvault.aiingestion.application.IngestionViews.EmailView;
import com.cymbalvault.aiingestion.application.IngestionViews.Overview;
import com.cymbalvault.aiingestion.application.IngestionViews.ProposalView;
import com.cymbalvault.aiingestion.application.IngestionViews.SessionView;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.collection.api.CymbalRegistration;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.IntakeFile;
import com.cymbalvault.media.api.MediaIntake.Permission;
import com.cymbalvault.media.api.MediaIntake.Purpose;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.sales.api.ListingPreparation;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registering a cymbal from files, with or without suggestions. */
@Service
@Transactional
public class IngestionService {

  private static final int MAX_FILES = 12;

  /** Documents travel whole and grow by a third on the way. Pictures are small by then. */
  private static final long MAX_DOCUMENT_BYTES = 18_000_000;

  private final IngestionSessionRepository sessions;
  private final MediaIntake intake;
  private final CymbalAnalyst analyst;
  private final SpeechService speech;
  private final PurchaseEmails emails;
  private final CymbalRegistration registration;
  private final AcquisitionRecording acquisitions;
  private final CymbalDeliveries deliveries;
  private final DraftLabels labels;
  private final ListingPreparation listings;
  private final Outbox outbox;
  private final DomainEventPublisher events;
  private final Clock clock;

  IngestionService(
      IngestionSessionRepository sessions,
      MediaIntake intake,
      CymbalAnalyst analyst,
      SpeechService speech,
      PurchaseEmails emails,
      CymbalRegistration registration,
      AcquisitionRecording acquisitions,
      CymbalDeliveries deliveries,
      DraftLabels labels,
      ListingPreparation listings,
      Outbox outbox,
      DomainEventPublisher events,
      Clock clock) {
    this.sessions = sessions;
    this.intake = intake;
    this.analyst = analyst;
    this.speech = speech;
    this.emails = emails;
    this.registration = registration;
    this.acquisitions = acquisitions;
    this.deliveries = deliveries;
    this.labels = labels;
    this.listings = listings;
    this.outbox = outbox;
    this.events = events;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Overview overview() {
    List<DraftView> drafts =
        sessions.findUnfinished().stream()
            .map(each ->
                new DraftView(
                    each.id(),
                    each.createdAt(),
                    each.status(),
                    intake.files(each.id()).size(),
                    emails.of(each.id()).map(EmailView::subject).orElse(null)))
            .filter(draft -> draft.files() > 0 || draft.subject() != null)
            .toList();
    return new Overview(analystView(), drafts, emails.mailbox());
  }

  @Transactional(readOnly = true)
  public SessionView view(UUID id) {
    IngestionSession session = load(id);
    return new SessionView(
        id,
        session.status(),
        session.sourceText(),
        session.note(),
        session.failure(),
        session.analyzedBy(),
        session.cymbalId(),
        analystView(),
        sessions.findForm(id),
        emails.of(id).orElse(null),
        session.proposals().stream()
            .map(each ->
                new ProposalView(
                    each.id(),
                    each.field(),
                    each.value(),
                    each.confidence(),
                    each.mediaId(),
                    each.evidence(),
                    each.review(),
                    each.confirmedValue()))
            .toList());
  }

  public UUID start() {
    IngestionSession session = IngestionSession.start(clock.instant());
    sessions.add(session);
    return session.id();
  }

  public Permission allowUpload(
      UUID id, Purpose purpose, String fileName, String contentType, long sizeBytes) {
    load(id).requireAcceptsFiles();
    if (intake.files(id).size() >= MAX_FILES) {
      throw new RuleViolationException(
          "too_many_files",
          "Add at most " + MAX_FILES + " files here. More can follow on the cymbal's page");
    }
    return intake.allowUpload(id, purpose, fileName, contentType, sizeBytes);
  }

  /**
   * Sends the files to the provider, because the owner asked for it. Only forwarded emails are read
   * without asking again, see {@link EmailJob}.
   */
  public void analyze(UUID id, String text, OwnerLanguage language) {
    if (!analyst.available()) {
      throw new RuleViolationException(
          "analysis_not_set_up", "Scanning is not set up. Fill in the details yourself");
    }
    IngestionSession session = load(id);
    session.startAnalysis(text, language);
    send(session);
  }

  /** Has the files read once more, with what the owner says about the earlier suggestions. */
  void correct(UUID id, String note, OwnerLanguage language) {
    if (!analyst.available()) {
      throw new RuleViolationException(
          "analysis_not_set_up", "Scanning is not set up. Fill in the details yourself");
    }
    IngestionSession session = load(id);
    session.correct(note, language);
    send(session);
  }

  private void send(IngestionSession session) {
    List<IntakeFile> files = intake.files(session.id());
    if (files.stream().anyMatch(file -> file.state() == State.PREPARING)) {
      throw new ConflictException("files_not_ready", "Wait until every picture is prepared");
    }
    List<IntakeFile> usable = files.stream().filter(file -> file.state() == State.USABLE).toList();
    if (usable.isEmpty() && session.sourceText() == null) {
      throw new RuleViolationException(
          "nothing_to_analyze", "Add a photo, a receipt or the text of the listing first");
    }
    if (usable.stream().filter(IntakeFile::document).mapToLong(IntakeFile::bytes).sum()
        > MAX_DOCUMENT_BYTES) {
      throw new RuleViolationException(
          "documents_too_large", "The PDF files are too large to analyze. Use screenshots instead");
    }
    sessions.save(session);
    outbox.add(AnalysisJob.TOPIC, session.id());
  }

  /**
   * Registers what the owner confirmed: the cymbal with its approved selling price, its purchase
   * and its QR label if there are any, and the files. Either all of it happens or nothing.
   *
   * @param language for a listing that is written at once
   */
  public Confirmed confirm(UUID id, Sheet sheet, Locale language) {
    IngestionSession session = load(id);
    session.requireUnfinished();
    List<IntakeFile> files = intake.files(id);
    if (files.stream()
        .noneMatch(file -> file.purpose() == Purpose.PHOTO && file.state() != State.UNUSABLE)) {
      throw new RuleViolationException("photo_required", "Add a photo of the cymbal first");
    }
    UUID cymbalId = registration.register(sheet.cymbal(), id);
    UUID acquisitionId =
        sheet.acquisition() == null ? null : acquisitions.record(cymbalId, sheet.acquisition());
    intake.attach(id, cymbalId, acquisitionId);
    labels.apply(id, files, sheet.label(), cymbalId);
    session.confirm(cymbalId, sheet.finalValues(), clock.instant());
    sessions.save(session);
    events.publishEventsOf(session);
    return new Confirmed(
        cymbalId, sheet.prepareListing() ? listings.start(cymbalId, language) : null);
  }

  /**
   * Takes what an email says about a delivery over to a cymbal of the same order. The owner has
   * decided that they belong together. Nothing else in the draft is needed afterwards.
   */
  public void applyNews(UUID id, UUID cymbalId) {
    IngestionSession session = load(id);
    boolean related =
        emails.of(id).stream()
            .flatMap(email -> email.sameOrder().stream())
            .anyMatch(other -> cymbalId.equals(other.cymbalId()));
    if (!related) {
      throw new RuleViolationException(
          "other_order", "This email is not about an order of that cymbal");
    }
    String from = session.proposed(ProposedField.EXPECTED_FROM);
    String by = session.proposed(ProposedField.EXPECTED_BY);
    String carrier = session.proposed(ProposedField.CARRIER);
    String tracking = session.proposed(ProposedField.TRACKING_NUMBER);
    if (from == null && by == null && carrier == null && tracking == null) {
      throw new RuleViolationException(
          "no_delivery_news", "Nothing about a delivery was found in this email");
    }
    // A single day needs no first one, and a wrong first one must not stop the rest.
    LocalDate last = by == null ? null : LocalDate.parse(by);
    LocalDate first = from == null ? null : LocalDate.parse(from);
    if (first != null && last != null && first.isAfter(last)) {
      first = null;
    }
    deliveries.update(cymbalId, new News(first, last, carrier, tracking));
    discard(id);
  }

  /** Keeps what the owner has typed, so that the draft can be continued later. */
  public void keepForm(UUID id, String form) {
    load(id).requireUnfinished();
    sessions.saveForm(id, form);
  }

  public void discard(UUID id) {
    IngestionSession session = load(id);
    session.discard();
    sessions.save(session);
    intake.discard(id);
  }

  private Analyst analystView() {
    return new Analyst(analyst.available(), analyst.name(), speech.available());
  }

  private IngestionSession load(UUID id) {
    return sessions
        .findById(id)
        .orElseThrow(() -> new NotFoundException("ingestion_not_found", "Draft not found"));
  }
}
