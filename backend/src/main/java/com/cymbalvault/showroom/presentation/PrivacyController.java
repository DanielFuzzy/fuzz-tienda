package com.cymbalvault.showroom.presentation;

import com.cymbalvault.showroom.application.ShopPrivacy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who answers for the data of clients. Public, like the privacy notice that shows it. */
@RestController
@RequestMapping("/api/showroom/privacy")
class PrivacyController {

  private final ShopPrivacy privacy;

  PrivacyController(ShopPrivacy privacy) {
    this.privacy = privacy;
  }

  @GetMapping
  ShopPrivacy privacy() {
    return privacy;
  }
}
