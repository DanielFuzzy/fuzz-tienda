package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
class AnalystConfiguration {

  @Bean
  CymbalAnalyst cymbalAnalyst(AiProperties properties) {
    return switch (properties.provider()) {
      case OPENAI -> new OpenAiAnalyst(properties);
      case CLAUDE -> new ClaudeAnalyst(properties);
    };
  }
}
