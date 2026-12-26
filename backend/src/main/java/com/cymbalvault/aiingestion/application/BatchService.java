package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.BatchDrafts.BatchDraft;
import com.cymbalvault.aiingestion.application.BatchViews.BatchDraftView;
import com.cymbalvault.aiingestion.application.BatchViews.BatchView;
import com.cymbalvault.aiingestion.application.BatchViews.GroupView;
import com.cymbalvault.aiingestion.application.BatchViews.OpenBatchView;
import com.cymbalvault.aiingestion.application.BatchViews.SheetView;
import com.cymbalvault.aiingestion.application.IngestionViews.Analyst;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.PhotoBatch;
import com.cymbalvault.aiingestion.domain.PhotoBatchRepository;
import com.cymbalvault.aiingestion.domain.PhotoGroup;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import com.cymbalvault.collection.api.CymbalModels;
import com.cymbalvault.collection.api.CymbalModels.ModelFacts;
import com.cymbalvault.collection.api.CymbalRegistration.NewCymbal;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.IntakeFile;
import com.cymbalvault.media.api.MediaIntake.Permission;
import com.cymbalvault.media.api.MediaIntake.Purpose;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.api.StoragePlanning;
import com.cymbalvault.storage.api.StoragePlanning.PlannedArrival;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registering several cymbals at once. Every group of photos becomes an ordinary draft, so each
 * cymbal is reviewed like any other. The storage plan always follows the sheets that are checked.
 */
@Service
@Transactional
public class BatchService {

  private static final String MEASURED = "MEASURED";

  private final PhotoBatchRepository batches;
  private final BatchDrafts drafts;
  private final IngestionSessionRepository sessions;
  private final IngestionService ingestions;
  private final MediaIntake intake;
  private final CymbalAnalyst analyst;
  private final CymbalModels models;
  private final StoragePlanning planning;
  private final Outbox outbox;
  private final Clock clock;

  BatchService(
      PhotoBatchRepository batches,
      BatchDrafts drafts,
      IngestionSessionRepository sessions,
      IngestionService ingestions,
      MediaIntake intake,
      CymbalAnalyst analyst,
      CymbalModels models,
      StoragePlanning planning,
      Outbox outbox,
      Clock clock) {
    this.batches = batches;
    this.drafts = drafts;
    this.sessions = sessions;
    this.ingestions = ingestions;
    this.intake = intake;
    this.analyst = analyst;
    this.models = models;
    this.planning = planning;
    this.outbox = outbox;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<OpenBatchView> unfinished() {
    return batches.findUnfinished().stream()
        .map(batch ->
            new OpenBatchView(
                batch.id(),
                batch.createdAt(),
                batch.status(),
                intake.files(batch.id()).size(),
                Math.max(batch.groups().size(), drafts.of(batch.id()).size())))
        // Nobody misses a batch without a single photo.
        .filter(batch -> batch.photos() > 0 || batch.cymbals() > 0)
        .toList();
  }

  @Transactional(readOnly = true)
  public BatchView view(UUID id) {
    PhotoBatch batch = load(id);
    Set<UUID> photos =
        intake.files(id).stream().map(IntakeFile::mediaId).collect(Collectors.toSet());
    List<Member> members = members(id);
    Map<UUID, ModelFacts> facts = modelsOf(members);
    return new BatchView(
        id,
        batch.status(),
        batch.createdAt(),
        batch.failure(),
        batch.groupedBy(),
        new Analyst(analyst.available(), analyst.name()),
        batch.groups().stream()
            .map(each ->
                new GroupView(
                    each.id(),
                    each.photos().stream().filter(photos::contains).toList(),
                    each.confidence(),
                    each.evidence()))
            .toList(),
        members.stream().map(each -> view(each, facts)).toList());
  }

  private static BatchDraftView view(Member member, Map<UUID, ModelFacts> models) {
    IngestionSession session = member.session();
    Sheet sheet = member.draft().sheet();
    ModelFacts model = sheet == null ? null : models.get(sheet.cymbal().modelId());
    SheetView checked =
        model == null
            ? null
            : new SheetView(
                nameOf(sheet.cymbal(), model),
                model.type(),
                model.diameterInches(),
                sheet.cymbal().weightGrams(),
                MEASURED.equals(sheet.cymbal().weightSource()),
                sheet.isOnItsWay());
    return new BatchDraftView(
        session.id(),
        session.status(),
        session.failure(),
        checked == null ? suggestedName(session) : checked.name(),
        checked,
        member.draft().changedSince() && !session.isFinished(),
        session.cymbalId());
  }

  private static String suggestedName(IngestionSession session) {
    String diameter = session.proposed(ProposedField.DIAMETER_INCHES);
    String name =
        Stream.of(
                session.proposed(ProposedField.MANUFACTURER),
                session.proposed(ProposedField.PRODUCT_LINE),
                session.proposed(ProposedField.MODEL_NAME),
                diameter == null ? null : diameter + "″")
            .filter(Objects::nonNull)
            .collect(Collectors.joining(" "));
    return name.isEmpty() ? null : name;
  }

  private static String nameOf(NewCymbal cymbal, ModelFacts model) {
    return cymbal.nickname() == null
        ? model.displayName()
        : model.displayName() + " (" + cymbal.nickname() + ")";
  }

  public UUID start() {
    PhotoBatch batch = PhotoBatch.start(clock.instant());
    batches.add(batch);
    return batch.id();
  }

  public Permission allowUpload(UUID id, String fileName, String contentType, long sizeBytes) {
    load(id).requireCollecting();
    if (intake.files(id).size() >= PhotoBatch.MAX_PHOTOS) {
      throw new RuleViolationException(
          "too_many_files", "Add at most " + PhotoBatch.MAX_PHOTOS + " photos at once");
    }
    return intake.allowUpload(id, Purpose.PHOTO, fileName, contentType, sizeBytes);
  }

  /** Sends the photos to the provider, because the owner asked for it. */
  public void suggestGroups(UUID id, OwnerLanguage language) {
    if (!analyst.available()) {
      throw new RuleViolationException(
          "analysis_not_set_up", "Scanning is not set up. Sort the photos yourself");
    }
    PhotoBatch batch = load(id);
    batch.startGrouping(language);
    if (preparedPhotos(id).stream().noneMatch(file -> file.state() == State.USABLE)) {
      throw new RuleViolationException("nothing_to_analyze", "Add some photos first");
    }
    batches.save(batch);
    outbox.add(GroupingJob.TOPIC, id);
  }

  /** What was suggested about a group stays known as long as the group exists. */
  public void arrange(UUID id, Map<UUID, List<UUID>> photosByGroup) {
    PhotoBatch batch = load(id);
    arrange(batch, photosByGroup);
    batches.save(batch);
  }

  private void arrange(PhotoBatch batch, Map<UUID, List<UUID>> photosByGroup) {
    Set<UUID> known =
        intake.files(batch.id()).stream().map(IntakeFile::mediaId).collect(Collectors.toSet());
    Map<UUID, PhotoGroup> before =
        batch.groups().stream().collect(Collectors.toMap(PhotoGroup::id, each -> each));
    List<PhotoGroup> arranged = new ArrayList<>();
    photosByGroup.forEach((groupId, photos) -> {
      PhotoGroup suggested = before.get(groupId);
      arranged.add(
          new PhotoGroup(
              groupId,
              photos.stream().filter(known::contains).toList(),
              suggested == null ? null : suggested.confidence(),
              suggested == null ? null : suggested.evidence()));
    });
    batch.arrange(arranged);
  }

  /**
   * Turns every group into a draft.
   *
   * @param scan whether each draft is sent to the provider at once
   */
  public void confirmGroups(
      UUID id, Map<UUID, List<UUID>> photosByGroup, boolean scan, OwnerLanguage language) {
    PhotoBatch batch = load(id);
    arrange(batch, photosByGroup);
    List<IntakeFile> photos = preparedPhotos(id);
    batch.confirmGroups(photos.stream().map(IntakeFile::mediaId).toList());
    if (batch.groups().stream().anyMatch(each -> sessions.findById(each.id()).isPresent())) {
      throw new ConflictException("group_used", "This group was used before. Reload the page");
    }
    batches.save(batch);
    intake.sort(
        id, batch.groups().stream().collect(Collectors.toMap(PhotoGroup::id, PhotoGroup::photos)));
    Set<UUID> usable = new HashSet<>();
    photos.stream()
        .filter(file -> file.state() == State.USABLE)
        .forEach(file -> usable.add(file.mediaId()));
    int position = 0;
    for (PhotoGroup group : batch.groups()) {
      sessions.add(IngestionSession.startFromGroup(group.id(), language, clock.instant()));
      drafts.add(id, group.id(), position++);
      if (scan && analyst.available() && group.photos().stream().anyMatch(usable::contains)) {
        ingestions.analyze(group.id(), null, language);
      }
    }
  }

  private List<IntakeFile> preparedPhotos(UUID id) {
    List<IntakeFile> files = intake.files(id);
    if (files.stream().anyMatch(file -> file.state() == State.PREPARING)) {
      throw new ConflictException("files_not_ready", "Wait until every picture is prepared");
    }
    return files;
  }

  /** The owner has checked one cymbal. It is only registered with the whole batch. */
  public void saveSheet(UUID id, UUID draftId, Sheet sheet, String form) {
    load(id).requireSorted();
    member(id, draftId).session().requireUnfinished();
    if (models.findAll(List.of(sheet.cymbal().modelId())).isEmpty()) {
      throw new NotFoundException("model_not_found", "Cymbal model not found");
    }
    drafts.saveSheet(draftId, sheet, form);
    replan(id);
  }

  public void removeDraft(UUID id, UUID draftId) {
    PhotoBatch batch = load(id);
    batch.requireSorted();
    member(id, draftId);
    ingestions.discard(draftId);
    replan(id);
    finishIfDone(batch);
  }

  /**
   * Registers one cymbal with everything that belongs to it, or changes nothing. The id of the
   * draft makes it safe to repeat: whoever is registered already is only reported again.
   */
  UUID register(UUID id, UUID draftId, Locale language) {
    PhotoBatch batch = load(id);
    Member member = member(id, draftId);
    if (member.session().status() == SessionStatus.CONFIRMED) {
      return member.session().cymbalId();
    }
    batch.requireSorted();
    if (member.draft().sheet() == null) {
      throw new RuleViolationException("sheet_missing", "Check this cymbal first");
    }
    if (member.draft().changedSince()) {
      throw new RuleViolationException(
          "sheet_changed", "Something was changed after you checked it. Check it again");
    }
    UUID cymbalId = ingestions.confirm(draftId, member.draft().sheet(), language).cymbalId();
    replan(id);
    finishIfDone(batch);
    return cymbalId;
  }

  /** Null unless it is registered. */
  @Transactional(readOnly = true)
  UUID registeredAs(UUID draftId) {
    return sessions.findById(draftId).map(IngestionSession::cymbalId).orElse(null);
  }

  /** Those that are registered stay. Everything else of the batch goes. */
  public void discard(UUID id) {
    PhotoBatch batch = load(id);
    List<Member> members = members(id);
    boolean anyRegistered =
        members.stream().anyMatch(each -> each.session().status() == SessionStatus.CONFIRMED);
    members.stream()
        .filter(each -> !each.session().isFinished())
        .forEach(each -> ingestions.discard(each.session().id()));
    batch.discard();
    batches.save(batch);
    intake.discard(id);
    if (anyRegistered) {
      replan(id);
    } else {
      planning.cancel(id);
    }
  }

  private void finishIfDone(PhotoBatch batch) {
    if (members(batch.id()).stream().allMatch(each -> each.session().isFinished())) {
      batch.finish();
      batches.save(batch);
    }
  }

  /** Whatever is still on its way gets a place when it arrives. */
  private void replan(UUID id) {
    List<Member> members =
        members(id).stream()
            .filter(each -> each.session().status() != SessionStatus.DISCARDED)
            .toList();
    Map<UUID, ModelFacts> facts = modelsOf(members);
    List<PlannedArrival> arrivals =
        members.stream()
            .filter(each -> each.draft().sheet() != null && !each.draft().sheet().isOnItsWay())
            .filter(each -> facts.containsKey(each.draft().sheet().cymbal().modelId()))
            .map(each -> {
              NewCymbal cymbal = each.draft().sheet().cymbal();
              ModelFacts model = facts.get(cymbal.modelId());
              return new PlannedArrival(
                  each.session().id(),
                  each.session().cymbalId(),
                  nameOf(cymbal, model),
                  model.type(),
                  model.diameterInches(),
                  cymbal.weightGrams(),
                  MEASURED.equals(cymbal.weightSource()));
            })
            .toList();
    planning.update(id, arrivals, members.stream().allMatch(each -> each.draft().sheet() != null));
  }

  private record Member(BatchDraft draft, IngestionSession session) {}

  private List<Member> members(UUID id) {
    return drafts.of(id).stream()
        .map(each -> new Member(each, sessions.findById(each.draftId()).orElseThrow()))
        .toList();
  }

  private Member member(UUID id, UUID draftId) {
    return members(id).stream()
        .filter(each -> each.session().id().equals(draftId))
        .findFirst()
        .orElseThrow(() -> new NotFoundException("ingestion_not_found", "Draft not found"));
  }

  private Map<UUID, ModelFacts> modelsOf(List<Member> members) {
    return models.findAll(
        members.stream()
            .map(each -> each.draft().sheet())
            .filter(Objects::nonNull)
            .map(sheet -> sheet.cymbal().modelId())
            .collect(Collectors.toSet()));
  }

  private PhotoBatch load(UUID id) {
    return batches
        .findById(id)
        .orElseThrow(() -> new NotFoundException("batch_not_found", "Batch not found"));
  }
}
