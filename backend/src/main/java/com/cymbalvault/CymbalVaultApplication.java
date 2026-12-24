package com.cymbalvault;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CymbalVaultApplication {

  public static void main(String[] args) {
    SpringApplication.run(CymbalVaultApplication.class, args);
  }
}
