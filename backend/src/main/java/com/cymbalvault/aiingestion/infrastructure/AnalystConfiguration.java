package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.CymbalAnalyst;
import com.cymbalvault.aiingestion.application.SpeechTranscriber;
import com.cymbalvault.studio.api.ScenePainter;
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

  @Bean
  SpeechTranscriber speechTranscriber(AiProperties properties) {
    return switch (properties.provider()) {
      case OPENAI -> new OpenAiTranscriber(properties);
      case CLAUDE -> new NoTranscriber("Claude (Anthropic)");
    };
  }

  @Bean
  ScenePainter scenePainter(AiProperties properties) {
    return switch (properties.provider()) {
      case OPENAI -> new OpenAiPainter(properties);
      case CLAUDE -> new NoPainter("Claude (Anthropic)");
    };
  }
}
