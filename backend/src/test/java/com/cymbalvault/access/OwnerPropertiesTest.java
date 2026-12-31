package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class OwnerPropertiesTest {

  private static final String HASH = "$2y$10$CpEmh8W.49phnxaxf7QqxubGSlgUmYz4ziXB80U6E/BTSVlmNRa0S";

  @EnableConfigurationProperties(OwnerProperties.class)
  static class Settings {}

  private static ApplicationContextRunner with(String hash, String email) {
    return new ApplicationContextRunner()
        .withUserConfiguration(Settings.class)
        .withPropertyValues(
            "cymbal-vault.owner.username=owner",
            "cymbal-vault.owner.password-hash=" + hash,
            "cymbal-vault.owner.email=" + email);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "change-me"})
  void hasNoPasswordWithoutAHash(String hash) {
    with(hash, "")
        .run(context -> {
          OwnerProperties owner = context.getBean(OwnerProperties.class);
          assertThat(owner.hasPassword()).isFalse();
          assertThat(owner.hasEmail()).isFalse();
          assertThat(owner.normalizedEmail()).isNull();
        });
  }

  @Test
  void opensWithAHashAndKeepsTheEmailInLowerCase() {
    with(HASH, " Daniel@Example.com ")
        .run(context -> {
          OwnerProperties owner = context.getBean(OwnerProperties.class);
          assertThat(owner.hasPassword()).isTrue();
          assertThat(owner.normalizedEmail()).isEqualTo("daniel@example.com");
          assertThat(owner.toString()).doesNotContain(HASH);
        });
  }

  @Test
  void refusesAPasswordThatIsNotHashed() {
    with("my-password", "").run(context -> assertThat(context).hasFailed());
  }

  @Test
  void refusesSomethingThatIsNoEmail() {
    with(HASH, "not an email").run(context -> assertThat(context).hasFailed());
  }
}
