package com.cymbalvault.identity.infrastructure;

import com.cymbalvault.identity.domain.VaultAddress;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

@Configuration(proxyBeanMethods = false)
class VaultAddressConfiguration {

  /** Printed labels carry this address for good, so it has no default outside development. */
  @Validated
  @ConfigurationProperties("cymbal-vault")
  record VaultProperties(
      @NotNull
          @Pattern(
              regexp = "https?://[^/\\s]+",
              message = "must be an origin such as https://vault.example.com")
          String publicUrl) {}

  @Bean
  VaultAddress vaultAddress(VaultProperties properties) {
    return new VaultAddress(properties.publicUrl());
  }
}
