package com.cymbalvault.acquisition.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.acquisition.application.ListingReader.Listing;
import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class WebListingReaderTest {

  private static final JsonMapper JSON = JsonMapper.shared();

  @Test
  void readsStructuredProductData() {
    Listing listing =
        page(
            """
            <script type="application/ld+json">{broken</script>
            <script type="application/ld+json">{"@graph":[{"@type":"WebPage"},{"@type":["Product"],
              "name":"Paiste 2002 Crash 18","offers":[{"price":"322.00","priceCurrency":"usd",
              "itemCondition":"https://schema.org/UsedCondition","seller":{"name":"Drum Shop"}}]}]}
            </script>
            """);
    assertThat(listing.title()).isEqualTo("Paiste 2002 Crash 18");
    assertThat(listing.price()).isEqualByComparingTo("322");
    assertThat(listing.currency()).isEqualTo("USD");
    assertThat(listing.condition()).isEqualTo("Used");
    assertThat(listing.seller()).isEqualTo("Drum Shop");
    assertThat(listing.source()).isEqualTo(AcquisitionSource.ONLINE_RETAILER);
  }

  @Test
  void fallsBackToMetaTags() {
    Listing listing =
        page(
            """
            <meta property="og:title" content="Ride 20"><meta property="og:site_name" content="Shop">
            <meta name="product:price:amount" content="199.50">
            <meta name="product:price:currency" content="EUR">
            """);
    assertThat(listing.price()).isEqualByComparingTo("199.50");
    assertThat(listing.seller()).isEqualTo("Shop");
  }

  @ParameterizedTest
  @ValueSource(strings = {"1.299,00", "from 99", "1,299.00", "-5", "1e9"})
  void leavesDoubtfulPricesOut(String price) {
    assertThat(
            page("<script type=\"application/ld+json\">{\"@type\":\"Product\",\"name\":\"A\",\"offers\":{\"price\":\"%s\",\"priceCurrency\":\"EUR\"}}</script>"
                    .formatted(price))
                .price())
        .isNull();
  }

  @Test
  void titleAloneIsNotAListing() {
    assertThat(
            new ListingPage(
                    Jsoup.parse(
                        "<meta property=\"og:title\" content=\"Log in\">", "https://a.example"),
                    JSON)
                .read())
        .isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "8.8.8.8, true",
    "93.184.216.34, true",
    "2606:4700::1111, true",
    "127.0.0.1, false",
    "0.0.0.0, false",
    "10.1.2.3, false",
    "172.16.0.1, false",
    "192.168.1.1, false",
    "169.254.169.254, false",
    "100.64.0.1, false",
    "198.18.0.1, false",
    "255.255.255.255, false",
    "::1, false",
    "::ffff:127.0.0.1, false",
    "fd12:3456::1, false",
    "fe80::1, false",
    "64:ff9b::7f00:1, false",
    "2002:7f00:1::, false"
  })
  void knowsPrivateAddresses(String address, boolean expected) throws Exception {
    assertThat(PublicAddresses.isPublic(InetAddress.getByName(address))).isEqualTo(expected);
  }

  /** The real client against a real local server, which must never receive a request. */
  @Test
  void neverConnectsToPrivateAddresses() throws Exception {
    AtomicInteger requests = new AtomicInteger();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          byte[] body = "<p>secret</p>".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "text/html");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    int port = server.getAddress().getPort();
    // Stands for a public name whose owner points it at a private address.
    WebListingReader reader = new WebListingReader(JSON, names("trap.example"));
    try {
      for (String host :
          new String[] {"127.0.0.1", "localhost", "[::1]", "[::ffff:127.0.0.1]", "trap.example"}) {
        assertThatThrownBy(() -> reader.read("http://" + host + ":" + port + "/"))
            .as(host)
            .hasMessage("Only pages on the public internet can be read");
      }
      for (String odd : new String[] {"http://2130706433:", "http://0x7f.1:", "http://127.1:"}) {
        assertThatThrownBy(() -> reader.read(odd + port + "/")).as(odd).isNotNull();
      }
      assertThatThrownBy(() -> reader.read("file:///etc/passwd")).isNotNull();
      assertThatThrownBy(() -> reader.read("http://user:pw@8.8.8.8/")).isNotNull();
      assertThat(requests).hasValue(0);
    } finally {
      reader.destroy();
      server.stop(0);
    }
  }

  private static Listing page(String html) {
    return new ListingPage(Jsoup.parse(html, "https://shop.example/crash"), JSON)
        .read()
        .orElseThrow();
  }

  private static DnsResolver names(String trap) {
    return new DnsResolver() {
      @Override
      public InetAddress[] resolve(String host) throws UnknownHostException {
        return host.equals(trap)
            ? new InetAddress[] {InetAddress.getByAddress(host, new byte[] {127, 0, 0, 1})}
            : SystemDefaultDnsResolver.INSTANCE.resolve(host);
      }

      @Override
      public String resolveCanonicalHostname(String host) {
        return host;
      }
    };
  }
}
