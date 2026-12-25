package com.cymbalvault.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class OwnerAccountTest {

  private static final String HASH = "$2y$10$CpEmh8W.49phnxaxf7QqxubGSlgUmYz4ziXB80U6E/BTSVlmNRa0S";

  @EnableConfigurationProperties(OwnerProperties.class)
  static class Settings {}

  private static ApplicationContextRunner with(String hash) {
    return new ApplicationContextRunner()
        .withUserConfiguration(Settings.class)
        .withPropertyValues(
            "cymbal-vault.owner.username=owner", "cymbal-vault.owner.password-hash=" + hash);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "change-me"})
  void isLockedWithoutAPassword(String hash) {
    with(hash)
        .run(context -> {
          UserDetailsService accounts =
              new SecurityConfiguration().ownerAccount(context.getBean(OwnerProperties.class));
          for (String name : new String[] {"owner", "", "change-me"}) {
            assertThatThrownBy(() -> accounts.loadUserByUsername(name))
                .isInstanceOf(UsernameNotFoundException.class);
          }
        });
  }

  @Test
  void opensWithAHash() {
    with(HASH)
        .run(context ->
            assertThat(
                    new SecurityConfiguration()
                        .ownerAccount(context.getBean(OwnerProperties.class))
                        .loadUserByUsername("owner")
                        .getPassword())
                .isEqualTo(HASH));
  }

  @Test
  void refusesAPasswordThatIsNotHashed() {
    with("my-password").run(context -> assertThat(context).hasFailed());
  }
}
