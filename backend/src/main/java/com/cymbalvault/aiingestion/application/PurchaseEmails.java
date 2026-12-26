package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.IngestionViews.EmailView;
import com.cymbalvault.aiingestion.application.IngestionViews.IgnoredEmail;
import com.cymbalvault.aiingestion.application.IngestionViews.Mailbox;
import com.cymbalvault.aiingestion.application.IngestionViews.SameOrder;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.ReceivedEmail;
import com.cymbalvault.aiingestion.domain.ReceivedEmailRepository;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emails about purchases that the owner forwards to the vault. */
@Service
@Transactional
public class PurchaseEmails {

  private static final Duration SHOW_IGNORED = Duration.ofDays(14);
  private static final int MAX_IGNORED = 3;

  private final PurchaseMailbox mailbox;
  private final ReceivedEmailRepository emails;
  private final IngestionSessionRepository sessions;
  private final Outbox outbox;
  private final Clock clock;

  PurchaseEmails(
      PurchaseMailbox mailbox,
      ReceivedEmailRepository emails,
      IngestionSessionRepository sessions,
      Outbox outbox,
      Clock clock) {
    this.mailbox = mailbox;
    this.emails = emails;
    this.sessions = sessions;
    this.outbox = outbox;
    this.clock = clock;
  }

  /** Remembers that an email has arrived. Everything else happens later, in the background. */
  public void announce(UnaryOperator<String> header, byte[] body) {
    if (!mailbox.available()) {
      throw new NotFoundException("mail_not_set_up", "Receiving emails is not set up");
    }
    mailbox
        .readNotice(header, body)
        .map(providerId -> ReceivedEmail.announced(providerId, clock.instant()))
        .filter(emails::add)
        .ifPresent(email -> outbox.add(EmailJob.TOPIC, email.id()));
  }

  Mailbox mailbox() {
    if (!mailbox.available()) {
      return new Mailbox(false, null, List.of(), List.of());
    }
    List<IgnoredEmail> ignored =
        emails.findIgnored(clock.instant().minus(SHOW_IGNORED), MAX_IGNORED).stream()
            .map(each -> new IgnoredEmail(each.sender(), each.receivedAt(), each.outcome()))
            .toList();
    return new Mailbox(true, mailbox.address(), mailbox.approved().entries(), ignored);
  }

  /** What the email said that a draft was made from, or empty for other drafts. */
  Optional<EmailView> of(UUID draftId) {
    return emails
        .findById(draftId)
        .map(email ->
            new EmailView(
                email.sender(),
                email.subject(),
                email.receivedAt(),
                email.orderNumber(),
                email.leftOut(),
                sameOrder(email)));
  }

  /** One order can hold several cymbals, so this is for the owner to judge. */
  private List<SameOrder> sameOrder(ReceivedEmail email) {
    if (email.orderNumber() == null) {
      return List.of();
    }
    return emails.findByOrder(email.orderNumber()).stream()
        .filter(other -> !other.id().equals(email.id()))
        .flatMap(other ->
            sessions.findById(other.id()).stream()
                .filter(session -> session.status() != SessionStatus.DISCARDED)
                .map(session ->
                    new SameOrder(
                        other.id(), other.subject(), other.receivedAt(), session.cymbalId())))
        .toList();
  }
}
