package com.cymbalvault.gifts.presentation;

import com.cymbalvault.gifts.application.GiftFinder;
import com.cymbalvault.gifts.application.GiftViews.FoundableGift;
import com.cymbalvault.gifts.application.GiftViews.OwnClaim;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

/**
 * Open to everybody without a sign-in. A visitor gets a random cookie with the first find, and none
 * for just looking. It is not a session and opens nothing else.
 */
@RestController
@RequestMapping("/api/showroom/gifts")
class ShowroomGiftController {

  private static final Duration REMEMBERED = Duration.ofDays(180);

  private final GiftFinder finder;
  private final boolean secure;
  private final String cookieName;
  private final SecureRandom random = new SecureRandom();

  ShowroomGiftController(
      GiftFinder finder, @Value("${server.servlet.session.cookie.secure:true}") boolean secure) {
    this.finder = finder;
    this.secure = secure;
    // Browsers accept this prefix only over https and only for exactly this host.
    this.cookieName = secure ? "__Host-visitor" : "visitor";
  }

  @GetMapping
  List<FoundableGift> visible(HttpServletRequest request) {
    return finder.visible(visitor(request));
  }

  @PostMapping("/{id}/discover")
  ResponseEntity<OwnClaim> discover(@PathVariable UUID id, HttpServletRequest request) {
    String known = visitor(request);
    String visitor = known == null ? newVisitor() : known;
    OwnClaim claim = finder.discover(id, visitor);
    ResponseCookie cookie =
        ResponseCookie.from(cookieName, visitor)
            .httpOnly(true)
            .secure(secure)
            .sameSite("Lax")
            .path("/")
            .maxAge(REMEMBERED)
            .build();
    return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(claim);
  }

  @GetMapping("/{id}/picture")
  ResponseEntity<byte[]> picture(@PathVariable UUID id, HttpServletRequest request) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_PNG)
        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
        .body(finder.picture(id, visitor(request)));
  }

  /** Anything that this class has not made counts as no cookie. */
  private String visitor(HttpServletRequest request) {
    var cookie = WebUtils.getCookie(request, cookieName);
    return cookie != null && cookie.getValue().matches("[0-9a-f]{32}") ? cookie.getValue() : null;
  }

  private String newVisitor() {
    byte[] bytes = new byte[16];
    random.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }
}
