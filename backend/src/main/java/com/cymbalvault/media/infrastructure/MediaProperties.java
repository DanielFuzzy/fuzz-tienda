package com.cymbalvault.media.infrastructure;

import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Where files live and how pictures are processed. The endpoint and keys are only for a local
 * stand-in; on AWS the SDK finds the region's endpoint and the credentials by itself.
 *
 * @param imageTool words to put before the libvips command names, to run them in a container
 */
@Validated
@ConfigurationProperties("cymbal-vault.media")
record MediaProperties(
    @NotBlank String bucket,
    @NotBlank String region,
    URI endpoint,
    String accessKey,
    String secretKey,
    @DefaultValue List<String> imageTool) {

  @Override
  public String toString() {
    return "MediaProperties[bucket=" + bucket + ", region=" + region + "]";
  }
}
