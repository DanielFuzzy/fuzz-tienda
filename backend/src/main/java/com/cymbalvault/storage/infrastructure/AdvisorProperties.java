package com.cymbalvault.storage.infrastructure;

import com.cymbalvault.storage.domain.AdvisorWeights;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Optional: how much each consideration counts, where it differs from the defaults (ADR 0021). */
@ConfigurationProperties("cymbal-vault.storage-advisor")
record AdvisorProperties(
    Double zone,
    Double sides,
    Double column,
    Double crowding,
    Double drawers,
    Double mirror,
    Double access) {

  AdvisorWeights weights() {
    AdvisorWeights usual = AdvisorWeights.DEFAULT;
    return new AdvisorWeights(
        zone == null ? usual.zone() : zone,
        sides == null ? usual.sides() : sides,
        column == null ? usual.column() : column,
        crowding == null ? usual.crowding() : crowding,
        drawers == null ? usual.drawers() : drawers,
        mirror == null ? usual.mirror() : mirror,
        access == null ? usual.access() : access);
  }

  @Configuration(proxyBeanMethods = false)
  static class Weights {
    @Bean
    AdvisorWeights advisorWeights(AdvisorProperties properties) {
      return properties.weights();
    }
  }
}
