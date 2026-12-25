package com.cymbalvault.access;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the browser may load files from and send them to, besides the application itself. It
 * follows from the settings of the bucket, unless origins are given.
 */
@ConfigurationProperties("cymbal-vault")
record FileOrigins(@DefaultValue List<String> fileOrigins, Bucket media) {

  record Bucket(
      String bucket, String region, String endpoint, @DefaultValue("false") boolean pathStyle) {}

  List<String> all() {
    if (!fileOrigins.isEmpty()) {
      return fileOrigins;
    }
    if (media.endpoint() == null || media.endpoint().isBlank()) {
      // AWS uses both forms.
      return List.of(
          "https://%s.s3.%s.amazonaws.com".formatted(media.bucket(), media.region()),
          "https://%s.s3.amazonaws.com".formatted(media.bucket()));
    }
    URI service = URI.create(media.endpoint().strip());
    String host = media.pathStyle() ? "" : media.bucket() + ".";
    return List.of(service.getScheme() + "://" + host + service.getAuthority());
  }
}
