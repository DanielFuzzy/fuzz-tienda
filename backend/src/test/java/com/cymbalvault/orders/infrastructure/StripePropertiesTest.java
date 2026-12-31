package com.cymbalvault.orders.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class StripePropertiesTest {

  // In two parts, so that nothing here looks like a real key.
  private static final String TEST = "sk_test_" + "made-up";
  private static final String LIVE = "sk_live_" + "made-up";
  private static final String HOOK = "whsec_made-up";

  @Test
  void isOffUntilBothSecretsAreSet() {
    assertThat(mode(null, null, false)).isEqualTo(Mode.OFF);
    assertThat(mode("", "", true)).isEqualTo(Mode.OFF);
    assertThat(mode(TEST, "change-me", false)).isEqualTo(Mode.OFF);
    assertThat(mode("change-me", HOOK, false)).isEqualTo(Mode.OFF);
    assertThat(mode(TEST, HOOK, false)).isEqualTo(Mode.TEST);
  }

  @Test
  void aKeyThatIsNoSecretKeyKeepsItOff() {
    assertThat(mode("pk_live_" + "made-up", HOOK, true)).isEqualTo(Mode.OFF);
  }

  @Test
  void liveKeysDoNothingUntilTheOwnerApproves() {
    assertThat(mode(LIVE, HOOK, false)).isEqualTo(Mode.LIVE_NOT_APPROVED);
    assertThat(mode(LIVE, HOOK, true)).isEqualTo(Mode.LIVE);
  }

  @Test
  void anUnknownCountryIsNotGuessed() {
    assertThat(mode(TEST, HOOK, false, " mx", "US")).isEqualTo(Mode.TEST);
    assertThat(mode(TEST, HOOK, false, "MX", "Mexico")).isEqualTo(Mode.OFF);
  }

  @Test
  void theSecretsStayOutOfLogs() {
    assertThat(settings(TEST, HOOK, false).toString()).doesNotContain("made-up");
  }

  @Test
  void amountsAreExactInCents() {
    assertThat(StripeGateway.cents(new Money(new BigDecimal("2500"), "MXN"))).isEqualTo(250_000);
    assertThat(StripeGateway.cents(new Money(new BigDecimal("0.29"), "USD"))).isEqualTo(29);
    assertThat(StripeGateway.cents(new Money(new BigDecimal("1234.5"), "USD"))).isEqualTo(123_450);
  }

  private static Mode mode(String key, String secret, boolean approved, String... countries) {
    return settings(key, secret, approved, countries).mode();
  }

  private static StripeProperties settings(
      String key, String secret, boolean approved, String... countries) {
    return new StripeProperties(
        key, secret, approved, List.of(countries), URI.create("https://stripe.invalid"));
  }
}
