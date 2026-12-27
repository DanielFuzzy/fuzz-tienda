package com.cymbalvault.studio.presentation;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.application.BackgroundService;
import com.cymbalvault.studio.application.BackgroundService.BackgroundView;
import com.cymbalvault.studio.domain.Background.Settings;
import com.cymbalvault.studio.domain.Light;
import com.cymbalvault.studio.domain.Placement;
import com.cymbalvault.studio.domain.Profile;
import com.cymbalvault.studio.domain.StudioView;
import com.cymbalvault.studio.domain.Variation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/studio")
class BackgroundController {

  private static final int LARGEST_MEGABYTES = 30;

  record PlacementRequest(@NotNull Double x, @NotNull Double y, @NotNull Double size) {}

  record VariationRequest(
      @NotNull Double across,
      @NotNull Double down,
      @NotNull Double scale,
      @NotNull Double framing,
      @NotNull Double rotation) {}

  record SettingsRequest(
      @NotBlank @Size(max = 80) String name,
      @NotNull Set<@NotNull Profile> profiles,
      @NotNull Set<@NotNull StudioView> views,
      @NotNull @Valid PlacementRequest placement,
      BigDecimal referenceInches,
      @NotNull Light light,
      @NotNull @Valid VariationRequest variation,
      @NotNull Boolean enabled) {

    Settings settings() {
      return new Settings(
          name.strip(),
          profiles,
          views,
          new Placement(placement.x(), placement.y(), placement.size()),
          referenceInches,
          light,
          new Variation(
              variation.across(),
              variation.down(),
              variation.scale(),
              variation.framing(),
              variation.rotation()),
          enabled);
    }
  }

  record CreatedResponse(UUID id) {}

  /**
   * @param picture null as long as there is no logo
   */
  record LogoResponse(String picture) {}

  private final BackgroundService backgrounds;

  BackgroundController(BackgroundService backgrounds) {
    this.backgrounds = backgrounds;
  }

  @GetMapping("/backgrounds")
  List<BackgroundView> all() {
    return backgrounds.all();
  }

  /** The body is the picture. It is rare and small enough not to need an upload to the bucket. */
  @PostMapping("/backgrounds")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse add(@RequestParam @NotBlank @Size(max = 80) String name, InputStream body)
      throws IOException {
    return new CreatedResponse(backgrounds.add(name.strip(), read(body)));
  }

  @PutMapping("/backgrounds/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(@PathVariable UUID id, @Valid @RequestBody SettingsRequest request) {
    backgrounds.change(id, request.settings());
  }

  @GetMapping("/logo")
  LogoResponse logo() {
    return new LogoResponse(backgrounds.logo().orElse(null));
  }

  @PutMapping("/logo")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void replaceLogo(InputStream body) throws IOException {
    backgrounds.replaceLogo(read(body));
  }

  private static byte[] read(InputStream body) throws IOException {
    int limit = LARGEST_MEGABYTES * 1_000_000;
    byte[] picture = body.readNBytes(limit + 1);
    if (picture.length > limit) {
      throw new RuleViolationException(
          "media_too_large", "The file can be at most " + LARGEST_MEGABYTES + " MB");
    }
    return picture;
  }
}
