package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.PurchaseMailbox.Attachment;
import com.cymbalvault.aiingestion.application.PurchaseMailbox.Email;
import com.cymbalvault.aiingestion.application.PurchaseMailbox.UnavailableEmailException;
import com.cymbalvault.aiingestion.domain.ApprovedSenders;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.OrderNumber;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.ReceivedEmail;
import com.cymbalvault.aiingestion.domain.ReceivedEmail.Outcome;
import com.cymbalvault.aiingestion.domain.ReceivedEmailRepository;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.Text;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns an email from an approved sender into a draft, and has it read when that is set up. The
 * owner still reviews and registers. Doing it twice stores the same files under the same ids.
 */
@Component
class EmailJob implements OutboxHandler {

  static final String TOPIC = "aiingestion.receive-email";

  /** For all attachments together. They are held in memory one at a time. */
  static final long MAX_BYTES = 18_000_000;

  /** Smaller pictures inside an email are logos and icons. */
  static final long MIN_INLINE_BYTES = 10_000;

  private static final int MAX_FILES = 12;
  private static final int MAX_TEXT = 10_000;

  private final PurchaseMailbox mailbox;
  private final ReceivedEmailRepository emails;
  private final IngestionSessionRepository sessions;
  private final MediaIntake intake;
  private final CymbalAnalyst analyst;
  private final Outbox outbox;
  private final TransactionTemplate transaction;
  private final Clock clock;

  EmailJob(
      PurchaseMailbox mailbox,
      ReceivedEmailRepository emails,
      IngestionSessionRepository sessions,
      MediaIntake intake,
      CymbalAnalyst analyst,
      Outbox outbox,
      PlatformTransactionManager transactions,
      Clock clock) {
    this.mailbox = mailbox;
    this.emails = emails;
    this.sessions = sessions;
    this.intake = intake;
    this.analyst = analyst;
    this.outbox = outbox;
    this.transaction = new TransactionTemplate(transactions);
    this.clock = clock;
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public void handle(UUID id) {
    Optional<ReceivedEmail> waiting = waiting(id);
    if (waiting.isEmpty()) {
      return;
    }
    ReceivedEmail announced = waiting.get();
    try {
      Email email = mailbox.fetch(announced.providerId());
      Optional<String> sender = ApprovedSenders.addressIn(email.from());
      if (sender.filter(mailbox.approved()::include).isEmpty()) {
        ignore(id, Outcome.SENDER_NOT_APPROVED, sender.orElse(null));
      } else if (!email.verified()) {
        ignore(id, Outcome.SENDER_NOT_VERIFIED, sender.get());
      } else {
        draft(announced, email, sender.get());
      }
    } catch (UnavailableEmailException exception) {
      ignore(id, exception.accessRefused() ? Outcome.ACCESS_REFUSED : Outcome.NOT_FETCHED, null);
    }
  }

  @Override
  public void giveUp(UUID id) {
    ignore(id, Outcome.NOT_FETCHED, null);
  }

  private void draft(ReceivedEmail announced, Email email, String sender) {
    UUID id = announced.id();
    int leftOut = keepAttachments(announced, email);
    boolean hasFiles = !intake.files(id).isEmpty();
    String subject = email.subject() == null ? "" : email.subject().strip();
    String everything = (subject + "\n\n" + email.text().strip()).strip();
    String order = OrderNumber.findIn(everything).orElse(null);
    String text = Text.shortened(everything, MAX_TEXT);
    transaction.executeWithoutResult(_ -> {
      if (waiting(id).isEmpty()) {
        return;
      }
      // Nobody is there to say which language to answer in, so it is the one of the last scan.
      OwnerLanguage language = sessions.findLastLanguage().orElse(OwnerLanguage.ENGLISH);
      IngestionSession session =
          IngestionSession.startFromEmail(id, text, language, clock.instant());
      boolean readable = hasFiles || session.sourceText() != null;
      if (analyst.available() && readable) {
        session.startAnalysis(text, language);
        outbox.add(AnalysisJob.TOPIC, id);
      }
      sessions.add(session);
      emails.save(announced.drafted(sender, subject, order, leftOut));
    });
  }

  /** Returns how many could not be kept, apart from small pictures that belong to the design. */
  private int keepAttachments(ReceivedEmail announced, Email email) {
    int kept = 0;
    int leftOut = 0;
    long bytes = 0;
    for (Attachment each : email.attachments()) {
      if (each.inline() && each.sizeBytes() < MIN_INLINE_BYTES) {
        continue;
      }
      Optional<byte[]> content =
          kept < MAX_FILES
              ? mailbox.download(announced.providerId(), each, MAX_BYTES - bytes)
              : Optional.empty();
      UUID mediaId =
          UUID.nameUUIDFromBytes(
              (announced.id() + "/" + each.id()).getBytes(StandardCharsets.UTF_8));
      if (content.isPresent()
          && intake.store(mediaId, announced.id(), each.fileName(), content.get())) {
        kept++;
        bytes += content.get().length;
      } else {
        leftOut++;
      }
    }
    return leftOut;
  }

  private void ignore(UUID id, Outcome why, String sender) {
    transaction.executeWithoutResult(
        _ -> waiting(id).ifPresent(email -> emails.save(email.ignored(why, sender))));
  }

  private Optional<ReceivedEmail> waiting(UUID id) {
    return emails.findById(id).filter(email -> email.outcome() == Outcome.WAITING);
  }
}
