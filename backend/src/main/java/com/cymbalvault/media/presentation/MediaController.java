package com.cymbalvault.media.presentation;

import com.cymbalvault.media.application.MediaQueries;
import com.cymbalvault.media.application.MediaQueries.Cover;
import com.cymbalvault.media.application.MediaQueries.IntakeCover;
import com.cymbalvault.media.application.MediaService;
import com.cymbalvault.media.application.MediaService.Upload;
import com.cymbalvault.media.application.MediaView;
import com.cymbalvault.media.domain.MediaDetails;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api")
@Tag(name = "Media", description = "Photos and recordings. Files travel directly to and from S3")
class MediaController {

  record UploadRequest(
      @NotNull MediaKind kind,
      @NotBlank @Size(max = 255) String fileName,
      @NotNull @Size(max = 100) String contentType,
      @NotNull Long sizeBytes) {}

  /** Send the file with PUT to the address, with exactly these headers. */
  record UploadResponse(
      UUID id, String uploadUrl, Map<String, String> headers, Instant expiresAt) {}

  record DetailsRequest(
      @NotNull Long version,
      @Size(max = 500) String caption,
      @PastOrPresent LocalDate takenOn,
      @Size(max = 200) String microphone,
      @Size(max = 200) String distance,
      @Size(max = 200) String room,
      @Size(max = 200) String technique) {}

  /** Turned by 180 degrees, compared with the original. */
  record OrientationRequest(@NotNull Long version, @NotNull Boolean turned) {}

  record EvidenceRequest(
      @NotBlank @Size(max = 255) String fileName,
      @NotNull @Size(max = 100) String contentType,
      @NotNull Long sizeBytes) {}

  record StatusResponse(MediaStatus status) {}

  private final MediaService media;
  private final MediaQueries queries;

  MediaController(MediaService media, MediaQueries queries) {
    this.media = media;
    this.queries = queries;
  }

  @GetMapping("/cymbals/{cymbalId}/media")
  List<MediaView> ofCymbal(@PathVariable UUID cymbalId) {
    return queries.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/media")
  @ResponseStatus(HttpStatus.CREATED)
  UploadResponse requestUpload(
      @PathVariable UUID cymbalId, @Valid @RequestBody UploadRequest request) {
    return permission(
        media.requestUpload(
            cymbalId,
            request.kind(),
            request.fileName(),
            request.contentType(),
            request.sizeBytes()));
  }

  @GetMapping("/acquisitions/{acquisitionId}/evidence")
  List<MediaView> evidenceFor(@PathVariable UUID acquisitionId) {
    return queries.evidenceFor(acquisitionId);
  }

  /** Files that wait until their cymbal is registered. */
  @GetMapping("/ingestions/{intakeId}/files")
  List<MediaView> ofIntake(@PathVariable UUID intakeId) {
    return queries.ofIntake(intakeId);
  }

  @PostMapping("/acquisitions/{acquisitionId}/evidence")
  @ResponseStatus(HttpStatus.CREATED)
  UploadResponse requestEvidence(
      @PathVariable UUID acquisitionId, @Valid @RequestBody EvidenceRequest request) {
    return permission(
        media.requestEvidence(
            acquisitionId, request.fileName(), request.contentType(), request.sizeBytes()));
  }

  private static UploadResponse permission(Upload upload) {
    return new UploadResponse(
        upload.mediaId(),
        upload.permission().url(),
        upload.permission().headers(),
        upload.permission().expiresAt());
  }

  @PostMapping("/media/{id}/completion")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void completeUpload(@PathVariable UUID id) {
    media.completeUpload(id);
  }

  @GetMapping("/media/{id}/status")
  StatusResponse status(@PathVariable UUID id) {
    return new StatusResponse(queries.statusOf(id));
  }

  @PostMapping("/media/{id}/retry")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void retry(@PathVariable UUID id) {
    media.retryProcessing(id);
  }

  @PutMapping("/media/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void describe(@PathVariable UUID id, @Valid @RequestBody DetailsRequest request) {
    media.describe(
        id,
        request.version(),
        new MediaDetails(
            request.caption(),
            request.takenOn(),
            request.microphone(),
            request.distance(),
            request.room(),
            request.technique()));
  }

  @PutMapping("/media/{id}/orientation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void orient(@PathVariable UUID id, @Valid @RequestBody OrientationRequest request) {
    media.orient(id, request.version(), request.turned());
  }

  @PostMapping("/media/{id}/cover")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void chooseAsCover(@PathVariable UUID id) {
    media.chooseAsCover(id);
  }

  @DeleteMapping("/media/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    media.remove(id);
  }

  @GetMapping("/ingestions/covers")
  List<IntakeCover> coversOfIntakes(@RequestParam @Size(max = 100) List<UUID> ids) {
    return queries.coversOfIntakes(ids);
  }

  @GetMapping("/media/covers")
  List<Cover> covers(@RequestParam @Size(max = 100) List<UUID> cymbalIds) {
    return queries.covers(cymbalIds);
  }
}
