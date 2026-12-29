package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.PhotoBatch;
import com.cymbalvault.aiingestion.domain.PhotoBatchRepository;
import com.cymbalvault.identity.api.QrLabelling;
import com.cymbalvault.identity.api.QrLabelling.LabelFacts;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.IntakeFile;
import com.cymbalvault.media.api.MediaIntake.Purpose;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The QR labels in the photos of a draft. The codes stay with their photos, so they always follow
 * the way the photos are sorted. Every way of registering a cymbal from photos comes through here.
 */
@Service
@Transactional(readOnly = true)
public class DraftLabels {

  /**
   * A code that could be the label of the cymbal.
   *
   * @param photos where it was found
   * @param alsoIn other drafts with a photo of the same code
   * @param unsure whether the photo may show another cymbal, because the one who sorted the photos
   *     was not sure
   */
  public record Candidate(
      String payload,
      QrLabelling.State status,
      UUID labelId,
      UUID cymbalId,
      String cymbalName,
      List<UUID> photos,
      List<UUID> alsoIn,
      boolean unsure) {}

  /**
   * @param searching whether some photos have not been looked at yet
   */
  public record Labels(boolean searching, List<Candidate> found) {}

  private final MediaIntake intake;
  private final QrLabelling labelling;
  private final IngestionSessionRepository sessions;
  private final PhotoBatchRepository batches;
  private final BatchDrafts drafts;

  DraftLabels(
      MediaIntake intake,
      QrLabelling labelling,
      IngestionSessionRepository sessions,
      PhotoBatchRepository batches,
      BatchDrafts drafts) {
    this.intake = intake;
    this.labelling = labelling;
    this.sessions = sessions;
    this.batches = batches;
    this.drafts = drafts;
  }

  public Labels of(UUID draftId) {
    requireKnown(draftId);
    List<IntakeFile> files = intake.files(draftId);
    return new Labels(
        isSearching(files),
        byCode(files).entrySet().stream()
            .map(each -> candidate(draftId, each.getKey(), each.getValue()))
            .toList());
  }

  /** What a code is that the owner has scanned for this draft. */
  public Candidate look(UUID draftId, String payload) {
    requireKnown(draftId);
    return candidate(
        draftId, payload, byCode(intake.files(draftId)).getOrDefault(payload, List.of()));
  }

  /**
   * Labels the new cymbal in the caller's transaction. A code that was found is never dropped or
   * assigned without the owner having decided it.
   *
   * @param files of the draft, from before they were attached to the cymbal
   * @param choice null when the owner was asked nothing, because there was nothing to ask
   */
  @Transactional
  public void apply(UUID draftId, List<IntakeFile> files, LabelChoice choice, UUID cymbalId) {
    Map<String, List<UUID>> found = byCode(files);
    if (choice == null) {
      if (isSearching(files)) {
        throw new ConflictException("files_not_ready", "Wait until every picture is prepared");
      }
      if (!found.isEmpty()) {
        throw new ConflictException(
            "label_undecided",
            "There is a QR code in the photos. Reload the page and decide what to do with it");
      }
      return;
    }
    if (choice.payload() == null) {
      return;
    }
    if (!choice.scanned()) {
      if (!found.containsKey(choice.payload())) {
        throw new ConflictException(
            "label_changed", "This QR code is not in the photos of this cymbal any more");
      }
      if (!choice.checked()
          && (found.size() > 1
              || isUnsure(draftId, found.get(choice.payload()))
              || !othersWith(draftId, choice.payload()).isEmpty())) {
        throw new ConflictException(
            "label_unchecked", "Confirm first that this QR code belongs to this cymbal");
      }
    }
    labelling.label(cymbalId, choice.payload());
  }

  private Candidate candidate(UUID draftId, String payload, List<UUID> photos) {
    LabelFacts facts = labelling.look(payload);
    return new Candidate(
        payload,
        facts.state(),
        facts.labelId(),
        facts.cymbalId(),
        facts.cymbalName(),
        photos,
        othersWith(draftId, payload),
        isUnsure(draftId, photos));
  }

  /** Receipts and screenshots have codes too, but not the label of the cymbal. */
  private static Map<String, List<UUID>> byCode(List<IntakeFile> files) {
    Map<String, List<UUID>> photos = new LinkedHashMap<>();
    for (IntakeFile file : files) {
      if (file.purpose() != Purpose.EVIDENCE) {
        for (String code : file.codes()) {
          photos.computeIfAbsent(code, _ -> new ArrayList<>()).add(file.mediaId());
        }
      }
    }
    return photos;
  }

  private static boolean isSearching(List<IntakeFile> files) {
    return files.stream()
        .anyMatch(file -> file.purpose() != Purpose.EVIDENCE && file.state() == State.PREPARING);
  }

  private List<UUID> othersWith(UUID draftId, String payload) {
    return intake.waitingWith(payload).stream()
        .filter(each -> !each.equals(draftId))
        .filter(
            each -> sessions.findById(each).filter(session -> !session.isFinished()).isPresent())
        .toList();
  }

  /**
   * The photos of a scan are sorted without asking the owner. A code in the only photo of a cymbal
   * is certain, and so is one that the owner has moved here.
   */
  private boolean isUnsure(UUID draftId, List<UUID> photos) {
    return drafts
        .batchOf(draftId)
        .flatMap(batches::findById)
        .filter(PhotoBatch::isAutomatic)
        .stream()
        .flatMap(batch -> batch.groups().stream())
        .filter(group -> group.id().equals(draftId))
        .anyMatch(group ->
            group.confidence() != null
                && group.confidence() != Confidence.HIGH
                && group.photos().size() > 1
                && !photos.isEmpty()
                && group.photos().containsAll(photos));
  }

  private void requireKnown(UUID draftId) {
    if (sessions.findById(draftId).isEmpty()) {
      throw new NotFoundException("ingestion_not_found", "Draft not found");
    }
  }
}
