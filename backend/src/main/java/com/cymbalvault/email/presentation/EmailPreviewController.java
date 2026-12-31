package com.cymbalvault.email.presentation;

import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmails;
import com.cymbalvault.email.application.Previews;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For admins: what each email of the shop looks like, and whether emails go out yet. */
@RestController
@RequestMapping("/api/emails")
class EmailPreviewController {

  record EmailsView(boolean accountEmails, boolean orderEmails, List<String> previews) {}

  private final Previews previews;
  private final ShopEmails emails;

  EmailPreviewController(Previews previews, ShopEmails emails) {
    this.previews = previews;
    this.emails = emails;
  }

  @GetMapping
  EmailsView list() {
    return new EmailsView(
        emails.on(ShopEmail.Kind.ACCOUNT), emails.on(ShopEmail.Kind.ORDER), previews.names());
  }

  /** The email as a page of its own, to open in a new tab. */
  @GetMapping("/previews/{name}")
  ResponseEntity<String> html(
      @PathVariable String name, @RequestParam(defaultValue = "es") String language) {
    return ResponseEntity.ok()
        .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
        .body(previews.render(name, language).html());
  }

  /** What mail programs show that can't show HTML, with the subject on top. */
  @GetMapping("/previews/{name}/text")
  ResponseEntity<String> text(
      @PathVariable String name, @RequestParam(defaultValue = "es") String language) {
    var email = previews.render(name, language);
    return ResponseEntity.ok()
        .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
        .body(email.subject() + "\n\n" + email.text());
  }
}
