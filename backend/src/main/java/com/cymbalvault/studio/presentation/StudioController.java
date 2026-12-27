package com.cymbalvault.studio.presentation;

import com.cymbalvault.studio.application.FaceService;
import com.cymbalvault.studio.application.FaceService.FaceView;
import com.cymbalvault.studio.application.StudioPhotoView;
import com.cymbalvault.studio.application.StudioService;
import com.cymbalvault.studio.domain.StudioView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class StudioController {

  /**
   * @param available false until the cut-out service has been set up
   */
  record StudioResponse(boolean available, List<StudioPhotoView> photos) {}

  /**
   * @param pair whether each photo shows both hi-hats. Absent means no
   */
  record StartRequest(@NotEmpty @Size(max = 20) List<@NotNull UUID> mediaIds, Boolean pair) {}

  /**
   * Without anything, a background is chosen by chance.
   *
   * @param backgroundId the background to use
   * @param compositionId an earlier picture to make again exactly as it was
   */
  record ComposeRequest(UUID backgroundId, UUID compositionId) {}

  record AcceptRequest(@NotNull StudioView view, @NotNull Long version) {}

  record ApproveRequest(@NotNull Long version) {}

  private final StudioService studio;
  private final FaceService faces;

  StudioController(StudioService studio, FaceService faces) {
    this.studio = studio;
    this.faces = faces;
  }

  @GetMapping("/studio/faces")
  List<FaceView> faces(@RequestParam @Size(max = 200) List<UUID> cymbalIds) {
    return faces.views(cymbalIds);
  }

  @GetMapping("/cymbals/{cymbalId}/studio")
  StudioResponse ofCymbal(@PathVariable UUID cymbalId) {
    return new StudioResponse(studio.available(), studio.ofCymbal(cymbalId));
  }

  @PostMapping("/cymbals/{cymbalId}/studio")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void start(@PathVariable UUID cymbalId, @Valid @RequestBody StartRequest request) {
    studio.start(cymbalId, request.mediaIds(), Boolean.TRUE.equals(request.pair()));
  }

  @PostMapping("/studio/photos/{id}/acceptance")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void accept(@PathVariable UUID id, @Valid @RequestBody AcceptRequest request) {
    studio.accept(id, request.view(), request.version());
  }

  @PostMapping("/studio/photos/{id}/composition")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void compose(@PathVariable UUID id, @RequestBody(required = false) ComposeRequest request) {
    if (request != null && request.compositionId() != null) {
      studio.restore(id, request.compositionId());
    } else {
      studio.compose(id, request == null ? null : request.backgroundId());
    }
  }

  @PostMapping("/studio/photos/{id}/approval")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void approve(@PathVariable UUID id, @Valid @RequestBody ApproveRequest request) {
    studio.approve(id, request.version());
  }

  @PostMapping("/studio/photos/{id}/rejection")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reject(@PathVariable UUID id) {
    studio.reject(id);
  }

  @PostMapping("/studio/photos/{id}/retry")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void retry(@PathVariable UUID id) {
    studio.retry(id);
  }
}
