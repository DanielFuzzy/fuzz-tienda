package com.cymbalvault.studio.presentation;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.LookService;
import com.cymbalvault.studio.application.LookService.LookPartView;
import com.cymbalvault.studio.domain.LookPart;
import com.cymbalvault.studio.domain.Placement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/studio/look")
class LookController {

  private static final int LARGEST_MEGABYTES = 30;

  record PlacementRequest(@NotNull Double x, @NotNull Double y, @NotNull Double size) {}

  private final LookService look;

  LookController(LookService look) {
    this.look = look;
  }

  @GetMapping
  List<LookPartView> current() {
    return look.current();
  }

  /** The body is the picture. It is rare and small enough not to need an upload to the bucket. */
  @PutMapping("/{part}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void replace(@PathVariable LookPart part, InputStream body) throws IOException {
    int limit = LARGEST_MEGABYTES * 1_000_000;
    byte[] picture = body.readNBytes(limit + 1);
    if (picture.length > limit) {
      throw new RuleViolationException(
          "media_too_large", "The file can be at most " + LARGEST_MEGABYTES + " MB");
    }
    look.replace(part, picture);
  }

  @PutMapping("/{part}/placement")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void place(@PathVariable LookPart part, @Valid @RequestBody PlacementRequest request) {
    look.place(part, new Placement(request.x(), request.y(), request.size()));
  }
}
