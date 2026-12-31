package com.cymbalvault;

import com.cymbalvault.access.GoogleTokensStub;
import com.cymbalvault.email.OutgoingStub;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * The whole application over a real PostgreSQL, S3 gateway and libvips. Tests share one context and
 * its containers, and run background work themselves.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "cymbal-vault.background-work=false")
@AutoConfigureMockMvc
@RecordApplicationEvents
@ActiveProfiles("dev")
@Import({
  PostgresContainerConfiguration.class,
  MediaContainersConfiguration.class,
  OutboxProbe.Configuration.class,
  RateServiceStub.Configuration.class,
  AiServiceStub.Configuration.class,
  CutOutServiceStub.Configuration.class,
  MailServiceStub.Configuration.class,
  ScoutProviderStub.Configuration.class,
  StripeStub.Configuration.class,
  GoogleTokensStub.Configuration.class,
  OutgoingStub.Configuration.class
})
public @interface IntegrationTest {}
