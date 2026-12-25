package com.cymbalvault.media.infrastructure;

import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Where files live and how pictures are processed. On AWS the SDK finds the region's endpoint by
 * itself, and everywhere it finds the credentials in the usual variables.
 *
 * @param endpoint for other services that speak S3
 * @param pathStyle whether that service wants the bucket in the path instead of the host name
 * @param imageTool words to put before the libvips command names, to run them in a container
 */
@Validated
@ConfigurationProperties("cymbal-vault.media")
record MediaProperties(
    @NotBlank String bucket,
    @NotBlank String region,
    URI endpoint,
    @DefaultValue("false") boolean pathStyle,
    String accessKey,
    String secretKey,
    @DefaultValue List<String> imageTool) {

  MediaProperties {
    endpoint = endpoint == null || endpoint.toString().isBlank() ? null : endpoint;
  }

  @Override
  public String toString() {
    return "MediaProperties[bucket=" + bucket + ", region=" + region + "]";
  }
}
