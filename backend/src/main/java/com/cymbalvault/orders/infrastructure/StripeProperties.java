package com.cymbalvault.orders.infrastructure;

import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.stripe.param.checkout.SessionCreateParams.ShippingAddressCollection.AllowedCountry;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The account with Stripe. Everything is optional: without both secrets nobody can pay online, and
 * a mistake here must not stop the shop.
 *
 * @param secretKey for test or live mode, which Stripe tells apart by its beginning
 * @param webhookSecret proves that an announcement comes from Stripe
 * @param liveApproved whether the owner has decided on shipping and taxes and wants to sell. Live
 *     keys do nothing without it
 * @param countries where the shop sends to, as codes such as MX. Without any, the payment page
 *     doesn't ask for an address
 * @param tax whether Stripe works out the tax that the prices include. It needs the address and the
 *     registrations of the shop in Stripe, and without them it finds none
 * @param taxCode what the shop sells, in Stripe's list. Tangible goods unless set
 * @param url only for tests, which talk to a stand-in
 */
@ConfigurationProperties("cymbal-vault.stripe")
record StripeProperties(
    String secretKey,
    String webhookSecret,
    @DefaultValue("false") boolean liveApproved,
    List<String> countries,
    @DefaultValue("false") boolean tax,
    @DefaultValue("txcd_99999999") String taxCode,
    @DefaultValue("https://api.stripe.com") URI url) {

  private static final Logger log = LoggerFactory.getLogger(StripeProperties.class);

  private static final String PLACEHOLDER = "change-me";

  StripeProperties {
    countries =
        countries == null
            ? List.of()
            : countries.stream()
                .filter(StripeProperties::isSet)
                .map(each -> each.strip().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
  }

  Mode mode() {
    if (!isSet(secretKey) || !isSet(webhookSecret)) {
      return Mode.OFF;
    }
    String key = secretKey.strip();
    boolean live = key.startsWith("sk_live_") || key.startsWith("rk_live_");
    if (!live && !key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
      log.warn("CYMBAL_STRIPE_SECRET_KEY is no secret key of Stripe, so paying online stays off");
      return Mode.OFF;
    }
    if (!countries.stream().allMatch(StripeProperties::known)) {
      log.warn("CYMBAL_CHECKOUT_COUNTRIES has an unknown country, so paying online stays off");
      return Mode.OFF;
    }
    if (!live) {
      return Mode.TEST;
    }
    if (!liveApproved) {
      log.warn("Stripe has live keys, but CYMBAL_CHECKOUT_LIVE is not true, so nobody can pay");
      return Mode.LIVE_NOT_APPROVED;
    }
    return Mode.LIVE;
  }

  List<AllowedCountry> allowedCountries() {
    return countries.stream().map(AllowedCountry::valueOf).toList();
  }

  private static boolean known(String country) {
    try {
      return AllowedCountry.valueOf(country) != AllowedCountry.ZZ;
    } catch (IllegalArgumentException _) {
      return false;
    }
  }

  private static boolean isSet(String value) {
    return value != null && !value.isBlank() && !value.strip().equals(PLACEHOLDER);
  }

  /** Keeps the secrets out of logs. */
  @Override
  public String toString() {
    return "StripeProperties[countries=" + countries + ", tax=" + tax + "]";
  }
}
