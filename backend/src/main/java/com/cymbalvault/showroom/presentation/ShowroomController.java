package com.cymbalvault.showroom.presentation;

import com.cymbalvault.media.api.ShowroomPhotos.Size;
import com.cymbalvault.showroom.application.ShopContact;
import com.cymbalvault.showroom.application.ShowroomService;
import com.cymbalvault.showroom.application.ShowroomViews.Exhibit;
import com.cymbalvault.showroom.application.ShowroomViews.ExhibitDetail;
import com.cymbalvault.studio.api.CymbalFaces.Side;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Open to everybody without a sign-in, and only for reading. Pictures pass through the application,
 * so neither links nor names of files in the private bucket get out.
 */
@RestController
@RequestMapping("/api/showroom")
class ShowroomController {

  private static final MediaType WEBP = MediaType.parseMediaType("image/webp");

  private final ShowroomService showroom;

  ShowroomController(ShowroomService showroom) {
    this.showroom = showroom;
  }

  @GetMapping("/contact")
  ShopContact contact() {
    return showroom.contact();
  }

  @GetMapping("/cymbals")
  List<Exhibit> exhibits() {
    return showroom.exhibits();
  }

  @GetMapping("/cymbals/{id}")
  ExhibitDetail exhibit(@PathVariable UUID id) {
    return showroom.exhibit(id);
  }

  @GetMapping("/cymbals/{id}/front")
  ResponseEntity<byte[]> front(@PathVariable UUID id) {
    return picture(showroom.face(id, Side.FRONT));
  }

  @GetMapping("/cymbals/{id}/back")
  ResponseEntity<byte[]> back(@PathVariable UUID id) {
    return picture(showroom.face(id, Side.BACK));
  }

  @GetMapping("/cymbals/{id}/photos/{photoId}")
  ResponseEntity<byte[]> photo(@PathVariable UUID id, @PathVariable UUID photoId) {
    return picture(showroom.photo(id, photoId, Size.LARGE));
  }

  @GetMapping("/cymbals/{id}/photos/{photoId}/small")
  ResponseEntity<byte[]> smallPhoto(@PathVariable UUID id, @PathVariable UUID photoId) {
    return picture(showroom.photo(id, photoId, Size.SMALL));
  }

  /** Short enough that a removed picture soon disappears. */
  private static ResponseEntity<byte[]> picture(byte[] webp) {
    return ResponseEntity.ok()
        .contentType(WEBP)
        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic())
        .body(webp);
  }
}
