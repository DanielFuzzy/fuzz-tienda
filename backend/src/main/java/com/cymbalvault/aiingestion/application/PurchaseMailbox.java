package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.ApprovedSenders;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/** Port to the service that receives emails for the vault. Their contents must not be logged. */
public interface PurchaseMailbox {

  /**
   * @param verified whether the service has proof that the email came from the address in "from"
   * @param text what a reader would see, possibly empty
   */
  record Email(
      String from, boolean verified, String subject, String text, List<Attachment> attachments) {
    @Override
    public String toString() {
      return "Email[attachments=" + attachments.size() + "]";
    }
  }

  /** Inline ones are part of the design of an email, such as logos, but also photos in it. */
  record Attachment(String id, String fileName, long sizeBytes, boolean inline) {}

  /** Not signed by the service, or no longer fresh. */
  final class UntrustedNoticeException extends RuntimeException {
    public UntrustedNoticeException(String message) {
      super(message);
    }
  }

  /** Asking again won't help. */
  final class UnavailableEmailException extends RuntimeException {
    private final boolean accessRefused;

    public UnavailableEmailException(String message, boolean accessRefused) {
      super(message);
      this.accessRefused = accessRefused;
    }

    public boolean accessRefused() {
      return accessRefused;
    }
  }

  boolean available();

  /** Where the owner forwards emails to. */
  String address();

  ApprovedSenders approved();

  /**
   * Reads what the service sends when an email arrives.
   *
   * @param header finds a header of the request by its name, or null
   * @return the id of the email, or empty for any other event
   * @throws UntrustedNoticeException for everything the service did not send itself
   */
  Optional<String> readNotice(UnaryOperator<String> header, byte[] body);

  Email fetch(String emailId);

  /** Empty when it is larger than allowed. */
  Optional<byte[]> download(String emailId, Attachment attachment, long maxBytes);
}
