package com.cymbalvault.email.application;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmails;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Writes the emails and hands them to the mail service, or logs them while sending is off. */
@Service
class EmailService implements ShopEmails {

  private static final Logger log = LoggerFactory.getLogger(EmailService.class);

  private final EmailProperties settings;
  private final Outgoing outgoing;
  private final Templates templates;

  EmailService(
      EmailProperties settings,
      Outgoing outgoing,
      @Value("${cymbal-vault.public-url}") String publicUrl) {
    this.settings = settings;
    this.outgoing = outgoing;
    this.templates = new Templates(publicUrl, !settings.replyAddress().isEmpty());
  }

  @Override
  public boolean on(ShopEmail.Kind kind) {
    return outgoing.on() && settings.from(kind).isPresent();
  }

  @Override
  public String shopInbox() {
    return settings.shopAddress();
  }

  @Override
  public boolean send(ShopEmail email) {
    String name = email.getClass().getSimpleName();
    if (email.to() == null || email.to().address() == null || email.to().address().isBlank()) {
      log.warn("The email {} has nobody to go to, so it was not sent", name);
      return false;
    }
    Rendered rendered;
    try {
      rendered = templates.render(email);
    } catch (RuntimeException exception) {
      log.warn("The email {} could not be written, so it was not sent", name, exception);
      return false;
    }
    Optional<String> from = settings.from(email.kind());
    if (!outgoing.on() || from.isEmpty()) {
      log.info("Sending emails is off, so the email {} was not sent, see docs/deployment.md", name);
      if (settings.logContent()) {
        log.info("It would have said: {}\n{}", rendered.subject(), rendered.text());
      }
      return false;
    }
    return outgoing.deliver(
        from.get(), email.to().address().strip(), settings.replyAddress(), rendered);
  }

  @Override
  public void sendSoon(ShopEmail email) {
    Runnable later = () -> Thread.ofVirtual().name("email").start(() -> send(email));
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              later.run();
            }
          });
    } else {
      later.run();
    }
  }
}
