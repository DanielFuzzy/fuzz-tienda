package com.cymbalvault.gifts.presentation;

import com.cymbalvault.gifts.application.GiftService;
import com.cymbalvault.gifts.application.GiftViews.ClaimView;
import com.cymbalvault.gifts.application.GiftViews.GiftView;
import com.cymbalvault.gifts.domain.Figure;
import com.cymbalvault.gifts.domain.GiftDetails;
import com.cymbalvault.gifts.domain.Placement;
import com.cymbalvault.shared.domain.RuleViolationException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/gifts")
@Tag(name = "Gifts", description = "Gifts that visitors can find in the display cases")
class GiftController {

  private static final int LARGEST_MEGABYTES = 30;

  record CreatedResponse(UUID id) {}

  record VersionRequest(@NotNull Long version) {}

  record PlacementBody(
      @NotNull Integer displayCase,
      @NotNull Integer column,
      @NotNull Double x,
      @NotNull Double size,
      @NotNull Double angle) {}

  record DetailsBody(
      @NotBlank String name,
      String description,
      String note,
      @NotNull Figure figure,
      @NotNull Integer totalQuantity,
      @NotNull Instant startsAt,
      @NotNull Instant endsAt,
      @NotNull Integer holdHours,
      @NotNull @Valid PlacementBody placement) {
    GiftDetails toDetails() {
      return new GiftDetails(
          name,
          description,
          note,
          figure,
          totalQuantity,
          startsAt,
          endsAt,
          holdHours,
          new Placement(
              placement.displayCase(),
              placement.column(),
              placement.x(),
              placement.size(),
              placement.angle()));
    }
  }

  record EditRequest(@NotNull Long version, @NotNull @Valid DetailsBody details) {}

  private final GiftService gifts;

  GiftController(GiftService gifts) {
    this.gifts = gifts;
  }

  @GetMapping
  List<GiftView> all() {
    return gifts.all();
  }

  @GetMapping("/{id}")
  GiftView one(@PathVariable UUID id) {
    return gifts.one(id);
  }

  /** Visitors don't see it before it is resumed for the first time. */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse create(@Valid @RequestBody DetailsBody request) {
    return new CreatedResponse(gifts.create(request.toDetails()));
  }

  @PutMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void edit(@PathVariable UUID id, @Valid @RequestBody EditRequest request) {
    gifts.edit(id, request.version(), request.details().toDetails());
  }

  @PostMapping("/{id}/pause")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void pause(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    gifts.pause(id, request.version());
  }

  @PostMapping("/{id}/resume")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void resume(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    gifts.resume(id, request.version());
  }

  @GetMapping(path = "/{id}/picture", produces = MediaType.IMAGE_PNG_VALUE)
  byte[] picture(@PathVariable UUID id) {
    return gifts.picture(id);
  }

  /** The body is the picture, like for the background of the studio. */
  @PutMapping("/{id}/picture")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void show(@PathVariable UUID id, InputStream body) throws IOException {
    int limit = LARGEST_MEGABYTES * 1_000_000;
    byte[] picture = body.readNBytes(limit + 1);
    if (picture.length > limit) {
      throw new RuleViolationException(
          "media_too_large", "The file can be at most " + LARGEST_MEGABYTES + " MB");
    }
    gifts.show(id, picture);
  }

  /** What visitors have found, the latest first. */
  @GetMapping("/claims")
  List<ClaimView> claims(@RequestParam(required = false) String code) {
    return gifts.claims(code);
  }

  @PostMapping("/claims/{claimId}/confirmation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirm(@PathVariable UUID claimId) {
    gifts.confirm(claimId);
  }

  @PostMapping("/claims/{claimId}/delivery")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void deliver(@PathVariable UUID claimId) {
    gifts.deliver(claimId);
  }

  @PostMapping("/claims/{claimId}/release")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void release(@PathVariable UUID claimId) {
    gifts.release(claimId);
  }
}
