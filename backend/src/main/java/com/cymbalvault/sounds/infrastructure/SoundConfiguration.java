package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.application.SoundLimits;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SoundProperties.class)
class SoundConfiguration {

  @Bean
  SoundLimits soundLimits(SoundProperties properties) {
    return properties.limits();
  }
}
