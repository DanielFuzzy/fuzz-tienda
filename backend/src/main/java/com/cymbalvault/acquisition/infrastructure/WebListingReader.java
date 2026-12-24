package com.cymbalvault.acquisition.infrastructure;

import com.cymbalvault.acquisition.application.ListingReader;
import com.cymbalvault.acquisition.infrastructure.PublicAddresses.PrivateAddressException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opens a page once, when the owner asks for it, and says who it is. Many marketplaces refuse that,
 * which is their right; the owner then types the details or attaches a screenshot.
 */
@Component
class WebListingReader implements ListingReader, DisposableBean {

  private static final int MAX_BYTES = 4_000_000;

  private final CloseableHttpClient http;
  private final JsonMapper json;

  @Autowired
  WebListingReader(JsonMapper json) {
    this(json, SystemDefaultDnsResolver.INSTANCE);
  }

  WebListingReader(JsonMapper json, DnsResolver names) {
    this.json = json;
    this.http =
        HttpClients.custom()
            .setConnectionManager(
                PoolingHttpClientConnectionManagerBuilder.create()
                    .setDnsResolver(new PublicAddresses(names))
                    .setDefaultConnectionConfig(
                        ConnectionConfig.custom()
                            .setConnectTimeout(Timeout.ofSeconds(5))
                            .setSocketTimeout(Timeout.ofSeconds(10))
                            .build())
                    .build())
            .setDefaultRequestConfig(
                RequestConfig.custom()
                    .setMaxRedirects(5)
                    .setResponseTimeout(Timeout.ofSeconds(10))
                    .build())
            .setUserAgent("Mozilla/5.0 (compatible; CymbalVault listing preview)")
            .disableCookieManagement()
            .disableAuthCaching()
            .disableAutomaticRetries()
            .build();
  }

  @Override
  public Listing read(String url) {
    HttpClientContext context = HttpClientContext.create();
    try {
      Document page =
          http.execute(
              new HttpGet(webAddress(url)),
              context,
              response -> {
                HttpEntity entity = response.getEntity();
                String type = entity == null ? null : entity.getContentType();
                if (response.getCode() != 200 || type == null || !type.contains("html")) {
                  return null;
                }
                // The charset comes from the page itself when the header does not name one.
                byte[] content = entity.getContent().readNBytes(MAX_BYTES);
                return Jsoup.parse(new ByteArrayInputStream(content), null, url);
              });
      if (page == null) {
        throw unreadable("This site doesn't let the vault read the page");
      }
      return new ListingPage(page, json)
          .read()
          .orElseThrow(() -> unreadable("The page doesn't say anything about a product"));
    } catch (PrivateAddressException _) {
      throw new RuleViolationException(
          "listing_address_refused", "Only pages on the public internet can be read");
    } catch (IOException _) {
      throw unreadable("The page can't be reached");
    }
  }

  private static URI webAddress(String url) {
    try {
      URI uri = new URI(url.strip());
      if (uri.getHost() != null
          && uri.getUserInfo() == null
          && ("https".equalsIgnoreCase(uri.getScheme())
              || "http".equalsIgnoreCase(uri.getScheme()))) {
        return uri;
      }
    } catch (URISyntaxException _) {
      // Reported below.
    }
    throw new RuleViolationException(
        "listing_url_invalid", "The listing address must start with https:// or http://");
  }

  private static RuleViolationException unreadable(String reason) {
    return new RuleViolationException(
        "listing_unreadable", reason + ". Enter the details yourself, or attach a screenshot");
  }

  @Override
  public void destroy() throws IOException {
    http.close();
  }
}
