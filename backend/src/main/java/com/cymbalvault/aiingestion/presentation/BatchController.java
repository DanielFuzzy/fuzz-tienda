package com.cymbalvault.aiingestion.presentation;

import com.cymbalvault.aiingestion.application.Approval;
import com.cymbalvault.aiingestion.application.BatchRegistration;
import com.cymbalvault.aiingestion.application.BatchService;
import com.cymbalvault.aiingestion.application.BatchViews.BatchView;
import com.cymbalvault.aiingestion.application.BatchViews.OpenBatchView;
import com.cymbalvault.aiingestion.application.BatchViews.RegisteredView;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.presentation.IngestionController.ConfirmationRequest;
import com.cymbalvault.aiingestion.presentation.IngestionController.LabelRequest;
import com.cymbalvault.aiingestion.presentation.IngestionController.StartedResponse;
import com.cymbalvault.aiingestion.presentation.IngestionController.UploadResponse;
import com.cymbalvault.media.api.MediaIntake.Permission;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batches")
@Tag(name = "Batches", description = "Registering several cymbals at once")
class BatchController {

  record PhotoRequest(
      @NotBlank @Size(max = 255) String fileName,
      @NotNull @Size(max = 100) String contentType,
      @NotNull Long sizeBytes) {}

  /** The caller chooses the id of a new group and keeps it. */
  record GroupRequest(@NotNull UUID id, @NotNull @Size(max = 100) List<@NotNull UUID> photos) {}

  record GroupsRequest(
      @NotNull @Size(max = 100) List<@NotNull @Valid GroupRequest> groups, Boolean scan) {

    Map<UUID, List<UUID>> photosByGroup() {
      Map<UUID, List<UUID>> all = new LinkedHashMap<>();
      groups.forEach(each -> all.put(each.id(), each.photos()));
      return all;
    }
  }

  record SheetRequest(
      @NotNull @Size(max = 60_000) String form, @NotNull @Valid ConfirmationRequest confirmation) {}

  record RegistrationRequest(@NotEmpty @Size(max = 100) List<@NotNull UUID> drafts) {}

  record PhotosRequest(@NotEmpty @Size(max = 100) Set<@NotNull UUID> photos, UUID draftId) {}

  record NoteRequest(@NotBlank @Size(max = 4_000) String note) {}

  record UploadNoteRequest(@Size(max = 4_000) String note) {}

  record ApprovalRequest(
      @NotNull @Size(max = 100) Set<@NotNull UUID> proposals,
      @Size(max = 30) Map<@NotNull ProposedField, @NotBlank @Size(max = 4_000) String> entered,
      Boolean weighed,
      @Valid LabelRequest label) {

    Approval toApproval() {
      return new Approval(
          proposals,
          entered == null ? Map.of() : entered,
          Boolean.TRUE.equals(weighed),
          label == null ? null : label.toChoice());
    }
  }

  record ApprovedResponse(UUID cymbalId) {}

  private final BatchService batches;
  private final BatchRegistration registration;

  BatchController(BatchService batches, BatchRegistration registration) {
    this.batches = batches;
    this.registration = registration;
  }

  @GetMapping
  List<OpenBatchView> unfinished() {
    return batches.unfinished();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  StartedResponse start() {
    return new StartedResponse(batches.start());
  }

  @GetMapping("/{id}")
  BatchView batch(@PathVariable UUID id) {
    return batches.view(id);
  }

  @PostMapping("/{id}/files")
  @ResponseStatus(HttpStatus.CREATED)
  UploadResponse allowUpload(@PathVariable UUID id, @Valid @RequestBody PhotoRequest request) {
    Permission permission =
        batches.allowUpload(id, request.fileName(), request.contentType(), request.sizeBytes());
    return new UploadResponse(
        permission.mediaId(), permission.uploadUrl(), permission.headers(), permission.expiresAt());
  }

  /** What the AI provider should know about all of the photos. Has to be there before the scan. */
  @PutMapping("/{id}/note")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void describe(@PathVariable UUID id, @Valid @RequestBody UploadNoteRequest request) {
    batches.describe(id, request.note());
  }

  /**
   * All photos are there. The AI provider finds out which cymbals they show and reads the details
   * of each. They appear in the batch one after the other.
   */
  @PostMapping("/{id}/scan")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void scan(@PathVariable UUID id, Locale locale) {
    batches.scan(id, OwnerLanguage.of(locale));
  }

  /** Without a draft the photos show a cymbal of their own. */
  @PostMapping("/{id}/photos/move")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void movePhotos(@PathVariable UUID id, @Valid @RequestBody PhotosRequest request, Locale locale) {
    batches.movePhotos(id, request.photos(), request.draftId(), OwnerLanguage.of(locale));
  }

  /** Removes the photos that belong to no cymbal. */
  @DeleteMapping("/{id}/photos")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void dropLeftPhotos(@PathVariable UUID id) {
    batches.dropLeftPhotos(id);
  }

  /** Has one cymbal read again, with what the owner says about it. */
  @PostMapping("/{id}/drafts/{draftId}/note")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void correct(
      @PathVariable UUID id,
      @PathVariable UUID draftId,
      @Valid @RequestBody NoteRequest request,
      Locale locale) {
    batches.correct(id, draftId, request.note(), OwnerLanguage.of(locale));
  }

  /** Registers one cymbal with the suggestions the owner has seen. Safe to repeat. */
  @PostMapping("/{id}/drafts/{draftId}/approval")
  ApprovedResponse approve(
      @PathVariable UUID id,
      @PathVariable UUID draftId,
      @Valid @RequestBody ApprovalRequest request,
      Locale locale) {
    return new ApprovedResponse(batches.approve(id, draftId, request.toApproval(), locale));
  }

  /** Sends the photos to the AI provider. The groups appear in the batch later. */
  @PostMapping("/{id}/grouping")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void suggestGroups(@PathVariable UUID id, Locale locale) {
    batches.suggestGroups(id, OwnerLanguage.of(locale));
  }

  @PutMapping("/{id}/groups")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void arrange(@PathVariable UUID id, @Valid @RequestBody GroupsRequest request) {
    batches.arrange(id, request.photosByGroup());
  }

  /** From now on every group is one cymbal with a draft of its own. */
  @PostMapping("/{id}/groups/confirmation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmGroups(
      @PathVariable UUID id, @Valid @RequestBody GroupsRequest request, Locale locale) {
    batches.confirmGroups(
        id, request.photosByGroup(), Boolean.TRUE.equals(request.scan()), OwnerLanguage.of(locale));
  }

  /** The owner has checked this cymbal. Nothing is registered yet. */
  @PutMapping("/{id}/drafts/{draftId}/sheet")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void saveSheet(
      @PathVariable UUID id, @PathVariable UUID draftId, @Valid @RequestBody SheetRequest request) {
    batches.saveSheet(id, draftId, request.confirmation().toSheet(), request.form());
  }

  @DeleteMapping("/{id}/drafts/{draftId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeDraft(@PathVariable UUID id, @PathVariable UUID draftId) {
    batches.removeDraft(id, draftId);
  }

  /** Registers these cymbals one by one and says what became of each. Safe to repeat. */
  @PostMapping("/{id}/registrations")
  List<RegisteredView> register(
      @PathVariable UUID id, @Valid @RequestBody RegistrationRequest request, Locale locale) {
    return registration.register(id, request.drafts(), locale);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void discard(@PathVariable UUID id) {
    batches.discard(id);
  }
}
