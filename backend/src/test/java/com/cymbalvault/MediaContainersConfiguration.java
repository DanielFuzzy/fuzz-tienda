package com.cymbalvault;

import java.nio.file.Path;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

/** An S3-compatible gateway that checks signatures, and the libvips used in development. */
@TestConfiguration(proxyBeanMethods = false)
class MediaContainersConfiguration {

  @Bean
  GenericContainer<?> s3() {
    return new GenericContainer<>("versity/versitygw:v1.12.0")
        .withEnv("ROOT_ACCESS_KEY", "dev-access")
        .withEnv("ROOT_SECRET_KEY", "dev-secret-key")
        .withCreateContainerCmdModifier(command -> command.withEntrypoint("sh", "-c"))
        // As an array, because a plain string would be split at its spaces.
        .withCommand(
            new String[] {
              "mkdir -p /data/cymbal-vault-dev && exec versitygw --health /health posix /data"
            })
        .withExposedPorts(7070)
        .waitingFor(Wait.forHttp("/health"));
  }

  @Bean
  GenericContainer<?> imaging() {
    return new GenericContainer<>(
        new ImageFromDockerfile("cymbal-vault-imaging-test", false)
            .withFileFromPath(".", Path.of("imaging")));
  }

  @Bean
  DynamicPropertyRegistrar mediaProperties(GenericContainer<?> s3, GenericContainer<?> imaging) {
    return registry -> {
      registry.add(
          "cymbal-vault.media.endpoint",
          () -> "http://" + s3.getHost() + ":" + s3.getMappedPort(7070));
      registry.add(
          "cymbal-vault.media.image-tool", () -> "docker,exec,-i," + imaging.getContainerId());
    };
  }
}
