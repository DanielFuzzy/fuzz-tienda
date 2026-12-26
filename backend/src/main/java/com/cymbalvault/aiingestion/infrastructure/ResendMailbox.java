package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.PurchaseMailbox;
import com.cymbalvault.aiingestion.domain.ApprovedSenders;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/** Receives emails through Resend. Its announcements are signed the way Svix does it. */
@Component
class ResendMailbox implements PurchaseMailbox {

  private static final Logger log = LoggerFactory.getLogger(ResendMailbox.class);

  /** How far the clocks may be apart, and how long a copied announcement could be used again. */
  private static final Duration TOLERANCE = Duration.ofMinutes(5);

  private static final Duration PATIENCE = Duration.ofSeconds(60);

  /** Far more than any receipt. The answer holds the text of the email, but no attachments. */
  private static final int MAX_ANSWER_BYTES = 10_000_000;

  /** Ids become part of addresses, so nothing else may be in them. */
  private static final String ID = "[A-Za-z0-9_-]{1,100}";

  record Notice(String type, NoticeData data) {}

  record NoticeData(String emailId) {}

  record Received(
      String from,
      String subject,
      String html,
      String text,
      Authentication authentication,
      List<File> attachments) {}

  record Authentication(String dmarc) {}

  record File(String id, String filename, String contentDisposition, String contentId, Long size) {}

  record Files(List<StoredFile> data) {}

  record StoredFile(String id, String downloadUrl) {
    @Override
    public String toString() {
      return "StoredFile[id=" + id + "]";
    }
  }

  private final MailProperties properties;
  private final JsonMapper json;
  private final Clock clock;

  /** Doesn't follow redirects, so that a request ends where it was sent. */
  private final HttpClient client =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

  ResendMailbox(MailProperties properties, JsonMapper json, Clock clock) {
    this.properties = properties;
    this.json = json.rebuild().propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE).build();
    this.clock = clock;
  }

  @Override
  public boolean available() {
    return properties.complete();
  }

  @Override
  public String address() {
    return properties.address().strip();
  }

  @Override
  public ApprovedSenders approved() {
    return properties.approved();
  }

  @Override
  public Optional<String> readNotice(UnaryOperator<String> header, byte[] body) {
    requireSigned(header, body);
    try {
      Notice notice = json.readValue(body, Notice.class);
      if (!"email.received".equals(notice.type()) || notice.data() == null) {
        return Optional.empty();
      }
      return Optional.ofNullable(notice.data().emailId()).filter(id -> id.matches(ID));
    } catch (JacksonException _) {
      return Optional.empty();
    }
  }

  private void requireSigned(UnaryOperator<String> header, byte[] body) {
    String id = header.apply("svix-id");
    String timestamp = header.apply("svix-timestamp");
    String signatures = header.apply("svix-signature");
    if (id == null
        || timestamp == null
        || signatures == null
        || !timestamp.matches("\\d{1,12}")
        || Math.abs(clock.instant().getEpochSecond() - Long.parseLong(timestamp))
            > TOLERANCE.toSeconds()) {
      throw new UntrustedNoticeException("Not signed, or too old");
    }
    byte[] expected = signature(id + "." + timestamp + ".", body);
    // Several, separated by spaces, while the secret is being replaced.
    for (String each : signatures.split(" ")) {
      if (each.startsWith("v1,")
          && MessageDigest.isEqual(expected, each.substring(3).getBytes(StandardCharsets.UTF_8))) {
        return;
      }
    }
    throw new UntrustedNoticeException("The signature is wrong");
  }

  private byte[] signature(String start, byte[] body) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(properties.secret(), "HmacSHA256"));
      mac.update(start.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder().encode(mac.doFinal(body));
    } catch (GeneralSecurityException exception) {
      throw new IllegalStateException(exception);
    }
  }

  @Override
  public Email fetch(String emailId) {
    Received email =
        ask("/emails/receiving/" + requireId(emailId) + "?html_format=cid", Received.class);
    return new Email(
        email.from(),
        email.authentication() != null && "pass".equals(email.authentication().dmarc()),
        EmailText.printable(email.subject()),
        EmailText.of(email.html(), email.text()),
        email.attachments() == null
            ? List.of()
            : email.attachments().stream()
                .map(file ->
                    new Attachment(
                        file.id(),
                        EmailText.printable(file.filename()),
                        file.size() == null ? 0 : file.size(),
                        "inline".equals(file.contentDisposition()) || file.contentId() != null))
                .toList());
  }

  @Override
  public Optional<byte[]> download(String emailId, Attachment attachment, long maxBytes) {
    if (attachment.sizeBytes() > maxBytes) {
      return Optional.empty();
    }
    // Asked for each time, because the addresses expire.
    Files files =
        ask("/emails/receiving/" + requireId(emailId) + "/attachments?limit=100", Files.class);
    Optional<URI> address =
        files.data().stream()
            .filter(file -> file.id().equals(attachment.id()) && file.downloadUrl() != null)
            .findFirst()
            .map(file -> downloadAddress(file.downloadUrl()));
    if (address.isEmpty()) {
      return Optional.empty();
    }
    // The address is enough. The key must not go anywhere but to the API.
    HttpResponse<InputStream> response = send(HttpRequest.newBuilder(address.get()));
    int limit = Math.toIntExact(maxBytes);
    byte[] content = read(response, limit + 1);
    if (response.statusCode() != 200) {
      throw new IllegalStateException(
          "Downloading an attachment was answered with " + response.statusCode());
    }
    return Optional.of(content).filter(bytes -> bytes.length <= limit);
  }

  /** The exceptions leave the address out, because it gives access to the file. */
  private URI downloadAddress(String text) {
    URI address;
    try {
      address = new URI(text);
    } catch (URISyntaxException _) {
      throw new IllegalStateException("The address of an attachment is not valid");
    }
    boolean stub = properties.url().getAuthority().equals(address.getAuthority());
    if (address.getHost() == null || !("https".equals(address.getScheme()) || stub)) {
      throw new IllegalStateException("The address of an attachment is not safe");
    }
    return address;
  }

  private <T> T ask(String path, Class<T> type) {
    HttpResponse<InputStream> response =
        send(
            HttpRequest.newBuilder(properties.url().resolve(path))
                .header("Authorization", "Bearer " + properties.apiKey().strip()));
    byte[] body = read(response, MAX_ANSWER_BYTES + 1);
    switch (response.statusCode()) {
      case 200 -> {
        if (body.length > MAX_ANSWER_BYTES) {
          throw new UnavailableEmailException("The email is too large", false);
        }
        return json.readValue(body, type);
      }
      case 401, 403 -> {
        log.warn("Resend refused the API key. It needs full access, not only sending");
        throw new UnavailableEmailException("The key was refused", true);
      }
      case 404 -> throw new UnavailableEmailException("The email is not there", false);
      default -> throw new IllegalStateException("Resend answered with " + response.statusCode());
    }
  }

  private HttpResponse<InputStream> send(HttpRequest.Builder request) {
    try {
      return client.send(request.timeout(PATIENCE).build(), BodyHandlers.ofInputStream());
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Reading an email was interrupted");
    }
  }

  private static byte[] read(HttpResponse<InputStream> response, int limit) {
    try (InputStream body = response.body()) {
      return body.readNBytes(limit);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static String requireId(String id) {
    if (!id.matches(ID)) {
      throw new UnavailableEmailException("Not the id of an email", false);
    }
    return id;
  }
}
