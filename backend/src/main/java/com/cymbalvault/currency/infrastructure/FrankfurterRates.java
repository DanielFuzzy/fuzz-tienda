package com.cymbalvault.currency.infrastructure;

import com.cymbalvault.currency.api.ExchangeRates.Rate;
import com.cymbalvault.currency.application.RateProvider;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Frankfurter (https://frankfurter.dev), a free service that can also be self-hosted. It learns a
 * pair of currencies and a day, nothing else.
 */
@Component
class FrankfurterRates implements RateProvider {

  private static final String ECB = "European Central Bank, via Frankfurter";
  private static final String BLENDED = "Average of several central banks, via Frankfurter";
  private static final MathContext PRECISION = new MathContext(10);

  /** Units per euro on one day. */
  private record Quotes(LocalDate day, Map<String, BigDecimal> perEuro) {}

  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
  private final JsonMapper json;
  private final String address;

  FrankfurterRates(
      JsonMapper json,
      @Value("${cymbal-vault.exchange-rates.url:https://api.frankfurter.dev}") String address) {
    this.json = json;
    this.address = address;
  }

  /**
   * The European Central Bank quotes against the euro. Asking for those numbers and dividing them
   * here avoids the coarse rounding of ready-made rates such as yen to euro.
   */
  @Override
  public Optional<Rate> fetch(String from, String to, LocalDate day) {
    String symbols = from + "," + to;
    return centralBank(symbols, day)
        .flatMap(quotes -> cross(quotes, from, to, ECB))
        .or(() -> blended(symbols, day).flatMap(quotes -> cross(quotes, from, to, BLENDED)));
  }

  private Optional<Quotes> centralBank(String symbols, LocalDate day) {
    return get("/v1/" + day + "?base=EUR&symbols=" + symbols)
        .map(body -> {
          Map<String, BigDecimal> perEuro = new HashMap<>();
          body.path("rates")
              .properties()
              .forEach(rate -> perEuro.put(rate.getKey(), rate.getValue().decimalValue()));
          return new Quotes(LocalDate.parse(body.path("date").asString()), perEuro);
        });
  }

  /** Covers more currencies. */
  private Optional<Quotes> blended(String symbols, LocalDate day) {
    return get("/v2/rates?date=" + day + "&base=EUR&quotes=" + symbols)
        .map(body -> {
          Map<String, BigDecimal> perEuro = new HashMap<>();
          body.forEach(
              rate -> perEuro.put(rate.path("quote").asString(), rate.path("rate").decimalValue()));
          return new Quotes(day, perEuro);
        });
  }

  private static Optional<Rate> cross(Quotes quotes, String from, String to, String source) {
    BigDecimal fromPerEuro = from.equals("EUR") ? BigDecimal.ONE : quotes.perEuro().get(from);
    BigDecimal toPerEuro = to.equals("EUR") ? BigDecimal.ONE : quotes.perEuro().get(to);
    if (fromPerEuro == null || toPerEuro == null || fromPerEuro.signum() <= 0) {
      return Optional.empty();
    }
    return Optional.of(new Rate(toPerEuro.divide(fromPerEuro, PRECISION), quotes.day(), source));
  }

  /** Empty when the service knows no such currency or day. */
  private Optional<JsonNode> get(String path) {
    try {
      HttpResponse<String> response =
          http.send(
              HttpRequest.newBuilder(URI.create(address + path))
                  .timeout(Duration.ofSeconds(15))
                  .build(),
              BodyHandlers.ofString());
      return switch (response.statusCode()) {
        case 200 -> Optional.of(json.readTree(response.body()));
        case 400, 404, 422 -> Optional.empty();
        default ->
            throw new IllegalStateException(
                "The exchange rate service answered " + response.statusCode());
      };
    } catch (IOException exception) {
      throw new IllegalStateException("The exchange rate service can't be reached", exception);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while fetching an exchange rate");
    }
  }
}
