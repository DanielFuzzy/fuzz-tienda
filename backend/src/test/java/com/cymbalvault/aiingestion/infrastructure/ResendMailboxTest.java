package com.cymbalvault.aiingestion.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.aiingestion.application.PurchaseMailbox.UntrustedNoticeException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ResendMailboxTest {

  /** The example from the documentation of Svix. */
  private static final String BODY = "{\"event_type\":\"ping\",\"data\":{\"success\":true}}";

  private static final long SENT = 1731705121;

  private final Map<String, String> headers =
      new HashMap<>(
          Map.of(
              "svix-id", "msg_loFOjxBNrRLzqYUf",
              "svix-timestamp", String.valueOf(SENT),
              "svix-signature", "v1,rAvfW3dJ/X/qxhsaXPOyyCGmRKsaKWcsNccKXlIktD0="));

  @Test
  void acceptsTheDocumentedExample() {
    assertThatCode(() -> read(BODY, SENT + 299)).doesNotThrowAnyException();
  }

  @Test
  void rejectsWhatWasChangedOrIsOld() {
    assertUntrusted(BODY + " ", SENT);
    assertUntrusted(BODY, SENT + 301);
    assertUntrusted(BODY, SENT - 301);
    headers.put("svix-id", "msg_other");
    assertUntrusted(BODY, SENT);
    headers.remove("svix-signature");
    assertUntrusted(BODY, SENT);
  }

  @Test
  void isOffUntilEverythingIsSet() {
    assertThat(properties("key", "whsec_YWJj", "a@b.test", "c@d.test").complete()).isTrue();
    assertThat(properties("change-me", "whsec_YWJj", "a@b.test", "c@d.test").complete()).isFalse();
    assertThat(properties("key", "change-me", "a@b.test", "c@d.test").complete()).isFalse();
    assertThat(properties("key", "whsec_", "a@b.test", "c@d.test").complete()).isFalse();
    assertThat(properties("key", "whsec_YWJj", "", "c@d.test").complete()).isFalse();
    assertThat(properties("key", "whsec_YWJj", "a@b.test", "change-me").complete()).isFalse();
    assertThat(properties("key", "whsec_YWJj", "a@b.test", "c@d.test"))
        .hasToString("MailProperties[complete=true]");
  }

  private void assertUntrusted(String body, long now) {
    assertThatThrownBy(() -> read(body, now)).isInstanceOf(UntrustedNoticeException.class);
  }

  private void read(String body, long now) {
    new ResendMailbox(
            properties("key", "whsec_plJ3nmyCDGBKInavdOK15jsl", "a@b.test", "c@d.test"),
            JsonMapper.shared(),
            Clock.fixed(Instant.ofEpochSecond(now), ZoneOffset.UTC))
        .readNotice(headers::get, body.getBytes(StandardCharsets.UTF_8));
  }

  private static MailProperties properties(
      String key, String secret, String address, String sender) {
    return new MailProperties(
        key, secret, address, List.of(sender), URI.create("https://api.resend.com"));
  }
}
