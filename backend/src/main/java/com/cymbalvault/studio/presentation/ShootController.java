package com.cymbalvault.studio.presentation;

import com.cymbalvault.studio.application.SceneService;
import com.cymbalvault.studio.application.SceneService.SceneView;
import com.cymbalvault.studio.application.ShootService;
import com.cymbalvault.studio.application.ShootView;
import com.cymbalvault.studio.domain.ShootStyle;
import com.cymbalvault.studio.domain.ShotRole;
import com.cymbalvault.studio.domain.Stand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.security.Principal;
import java.util.List;
import java.util.Map;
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

/** Only for the owner. What visitors see comes from the showroom. */
@RestController
@RequestMapping("/api")
class ShootController {

  record PlanRequest(@NotNull ShootStyle style) {}

  /**
   * @param photos the photo for each picture. Those without one are not made
   */
  record ReplanRequest(
      @NotNull Map<@NotNull ShotRole, @NotNull UUID> photos,
      @NotNull Stand stand,
      @NotNull Long version) {}

  /**
   * @param sceneId an existing room, or null to have a new one painted
   */
  record StartRequest(UUID sceneId, @NotNull Long version) {}

  record AgainRequest(@NotNull ShotRole role, UUID photoId, @NotNull Long version) {}

  record VersionRequest(@NotNull Long version) {}

  record CreatedResponse(UUID id) {}

  private final ShootService shoots;
  private final SceneService scenes;

  ShootController(ShootService shoots, SceneService scenes) {
    this.shoots = shoots;
    this.scenes = scenes;
  }

  @GetMapping("/studio/scenes")
  List<SceneView> scenes() {
    return scenes.all();
  }

  /** The body is the picture. */
  @PostMapping("/studio/scenes")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse addScene(@RequestParam ShootStyle style, InputStream body, Principal owner)
      throws IOException {
    return new CreatedResponse(scenes.add(style, BackgroundController.read(body), owner.getName()));
  }

  @GetMapping(value = "/studio/scenes/{id}/picture", produces = MediaType.IMAGE_JPEG_VALUE)
  byte[] builtInScene(@PathVariable UUID id) {
    return scenes.builtIn(id);
  }

  @GetMapping("/cymbals/{cymbalId}/shoots")
  ShootView ofCymbal(@PathVariable UUID cymbalId) {
    return shoots.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/shoots")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse plan(
      @PathVariable UUID cymbalId, @Valid @RequestBody PlanRequest request, Principal owner) {
    return new CreatedResponse(shoots.plan(cymbalId, request.style(), owner.getName()));
  }

  @PutMapping("/studio/shoots/{id}/plan")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void replan(@PathVariable UUID id, @Valid @RequestBody ReplanRequest request) {
    shoots.replan(id, request.photos(), request.stand(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/start")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void start(@PathVariable UUID id, @Valid @RequestBody StartRequest request) {
    shoots.start(id, request.sceneId(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/cancellation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    shoots.cancel(id, request.version());
  }

  @PostMapping("/studio/shoots/{id}/pictures")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void again(@PathVariable UUID id, @Valid @RequestBody AgainRequest request) {
    shoots.again(id, request.role(), request.photoId(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/pictures/{shotId}/approval")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void approve(
      @PathVariable UUID id,
      @PathVariable UUID shotId,
      @Valid @RequestBody VersionRequest request,
      Principal owner) {
    shoots.approve(id, shotId, owner.getName(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/pictures/{shotId}/rejection")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reject(
      @PathVariable UUID id,
      @PathVariable UUID shotId,
      @Valid @RequestBody VersionRequest request,
      Principal owner) {
    shoots.reject(id, shotId, owner.getName(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/publication")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void publish(@PathVariable UUID id, @Valid @RequestBody VersionRequest request, Principal owner) {
    shoots.publish(id, owner.getName(), request.version());
  }

  @PostMapping("/studio/shoots/{id}/withdrawal")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void withdraw(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    shoots.withdraw(id, request.version());
  }
}
