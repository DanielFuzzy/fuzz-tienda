package com.cymbalvault.aiingestion.domain;

import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.UUID;

/**
 * An email about a purchase that reached the vault. Only the owner's approved senders get a draft,
 * which then has the id of the email. An email never registers anything.
 *
 * @param providerId what the receiving service calls it
 * @param sender null until the email has been read, like everything after it
 * @param leftOut how many attachments are not in the draft
 */
public record ReceivedEmail(
    UUID id,
    String providerId,
    Instant receivedAt,
    Outcome outcome,
    String sender,
    String subject,
    String orderNumber,
    int leftOut) {

  public enum Outcome {
    WAITING,
    DRAFTED,
    SENDER_NOT_APPROVED,
    /** It carries an approved address, but nothing proves that it came from there. */
    SENDER_NOT_VERIFIED,
    NOT_FETCHED,
    /** The receiving service did not accept the key. */
    ACCESS_REFUSED
  }

  public static ReceivedEmail announced(String providerId, Instant now) {
    return new ReceivedEmail(
        UUID.randomUUID(), providerId, now, Outcome.WAITING, null, null, null, 0);
  }

  public ReceivedEmail drafted(String from, String about, String order, int attachmentsLeftOut) {
    return new ReceivedEmail(
        id,
        providerId,
        receivedAt,
        Outcome.DRAFTED,
        Text.shortened(from, 320),
        Text.shortened(about, 300),
        order,
        attachmentsLeftOut);
  }

  /** The sender may be null when it is not known. Nothing else about the email is kept. */
  public ReceivedEmail ignored(Outcome why, String from) {
    return new ReceivedEmail(
        id, providerId, receivedAt, why, Text.shortened(from, 320), null, null, 0);
  }
}
