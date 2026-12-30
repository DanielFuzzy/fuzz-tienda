package com.cymbalvault.sounds.presentation;

import com.cymbalvault.sounds.application.CategoryService;
import com.cymbalvault.sounds.application.SoundService;
import com.cymbalvault.sounds.application.SoundViews.Categories;
import com.cymbalvault.sounds.application.SoundViews.Profile;
import com.cymbalvault.sounds.application.SoundViews.Row;
import com.cymbalvault.sounds.application.SoundViews.UseView;
import com.cymbalvault.sounds.domain.Recording.CaptureMethod;
import com.cymbalvault.sounds.domain.Recording.Origin;
import com.cymbalvault.sounds.domain.StrikePoint;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for the owner. What visitors hear comes from the showroom. */
@RestController
@RequestMapping("/api")
class SoundController {

  /** Everything but the first three is what the owner says. Absent means unknown. */
  record AddRequest(
      @NotNull UUID mediaId,
      @NotNull UUID categoryId,
      @NotNull CaptureMethod captureMethod,
      @Size(max = 200) String deviceLabel,
      @Size(max = 120) String microphone,
      @Size(max = 120) String audioInterface,
      @Size(max = 2000) String notes) {}

  record DescribeRequest(
      @NotNull UUID categoryId,
      @Size(max = 120) String microphone,
      @Size(max = 120) String audioInterface,
      @Size(max = 2000) String notes,
      @NotNull Long version) {}

  /**
   * @param from seconds of the original, or null to let the app find the start
   * @param to the same for the end
   */
  record AgainRequest(Double from, Double to, @NotNull Long version) {}

  record ApproveRequest(@NotNull UUID takeId, @NotNull Long version) {}

  record VersionRequest(@NotNull Long version) {}

  record CategoryRequest(@NotBlank @Size(max = 80) String label) {}

  record PointRequest(@NotNull UUID categoryId, @NotNull Double x, @NotNull Double y) {}

  /** Complete: whatever is left out goes back to its usual point. */
  record PointsRequest(@NotNull @Size(max = 20) List<@NotNull @Valid PointRequest> points) {}

  record UseRequest(
      @NotNull UUID categoryId,
      @NotNull Boolean required,
      @NotNull Boolean active,
      Double x,
      Double y) {}

  record UsesRequest(@NotNull @Size(max = 20) List<@NotNull @Valid UseRequest> uses) {}

  record CreatedResponse(UUID id) {}

  private final SoundService sounds;
  private final CategoryService categories;

  SoundController(SoundService sounds, CategoryService categories) {
    this.sounds = sounds;
    this.categories = categories;
  }

  @GetMapping("/sounds")
  List<Row> library() {
    return sounds.library();
  }

  @GetMapping("/cymbals/{cymbalId}/sounds")
  Profile profile(@PathVariable UUID cymbalId) {
    return sounds.profile(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/sounds")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse add(
      @PathVariable UUID cymbalId, @Valid @RequestBody AddRequest request, Principal owner) {
    Origin origin =
        new Origin(
            request.captureMethod(),
            request.deviceLabel(),
            request.microphone(),
            request.audioInterface(),
            request.notes());
    return new CreatedResponse(
        sounds.add(cymbalId, request.mediaId(), request.categoryId(), origin, owner.getName()));
  }

  @PutMapping("/cymbals/{cymbalId}/strike-points")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void strike(@PathVariable UUID cymbalId, @Valid @RequestBody PointsRequest request) {
    Map<UUID, StrikePoint> points = new HashMap<>();
    request
        .points()
        .forEach(each -> points.put(each.categoryId(), new StrikePoint(each.x(), each.y())));
    sounds.strike(cymbalId, points);
  }

  @PutMapping("/sounds/{id}/details")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void describe(@PathVariable UUID id, @Valid @RequestBody DescribeRequest request) {
    Origin said =
        new Origin(null, null, request.microphone(), request.audioInterface(), request.notes());
    sounds.describe(id, request.categoryId(), said, request.version());
  }

  @PostMapping("/sounds/{id}/takes")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void again(@PathVariable UUID id, @Valid @RequestBody AgainRequest request) {
    sounds.again(id, request.from(), request.to(), request.version());
  }

  @PostMapping("/sounds/{id}/approval")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void approve(@PathVariable UUID id, @Valid @RequestBody ApproveRequest request, Principal owner) {
    sounds.approve(id, request.takeId(), owner.getName(), request.version());
  }

  @PostMapping("/sounds/{id}/rejection")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reject(@PathVariable UUID id, @Valid @RequestBody VersionRequest request, Principal owner) {
    sounds.reject(id, owner.getName(), request.version());
  }

  @GetMapping("/sound-categories")
  Categories categories() {
    return categories.all();
  }

  @PostMapping("/sound-categories")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse addCategory(@Valid @RequestBody CategoryRequest request) {
    return new CreatedResponse(categories.add(request.label()));
  }

  @PutMapping("/sound-categories/types/{type}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void assign(@PathVariable String type, @Valid @RequestBody UsesRequest request) {
    categories.assign(
        type,
        request.uses().stream()
            .map(use ->
                new UseView(use.categoryId(), use.required(), use.active(), use.x(), use.y()))
            .toList());
  }
}
