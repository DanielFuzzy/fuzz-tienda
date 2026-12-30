package com.cymbalvault.sounds.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.collection.api.CymbalDirectory.PhysicalFacts;
import com.cymbalvault.media.api.CymbalRecordings;
import com.cymbalvault.media.api.CymbalRecordings.Source;
import com.cymbalvault.shared.application.Outbox;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.sounds.api.ApprovedSounds;
import com.cymbalvault.sounds.application.SoundViews.Profile;
import com.cymbalvault.sounds.application.SoundViews.RecordingView;
import com.cymbalvault.sounds.application.SoundViews.Row;
import com.cymbalvault.sounds.application.SoundViews.Slot;
import com.cymbalvault.sounds.application.SoundViews.TakeView;
import com.cymbalvault.sounds.application.SoundViews.Unassigned;
import com.cymbalvault.sounds.domain.CategoryRepository;
import com.cymbalvault.sounds.domain.CategoryUse;
import com.cymbalvault.sounds.domain.Readiness;
import com.cymbalvault.sounds.domain.Recording;
import com.cymbalvault.sounds.domain.Recording.Facts;
import com.cymbalvault.sounds.domain.Recording.Origin;
import com.cymbalvault.sounds.domain.RecordingRepository;
import com.cymbalvault.sounds.domain.RecordingStatus;
import com.cymbalvault.sounds.domain.StrikePoint;
import com.cymbalvault.sounds.domain.StrikePointRepository;
import com.cymbalvault.sounds.domain.Take;
import com.cymbalvault.sounds.domain.Take.Result;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The sounds of single cymbals: what was recorded, what is missing, and what visitors may hear. */
@Service
public class SoundService implements ApprovedSounds {

  private final RecordingRepository recordings;
  private final CategoryRepository categories;
  private final StrikePointRepository points;
  private final CymbalRecordings files;
  private final CymbalDirectory cymbals;
  private final SoundLimits limits;
  private final Outbox outbox;
  private final Clock clock;

  SoundService(
      RecordingRepository recordings,
      CategoryRepository categories,
      StrikePointRepository points,
      CymbalRecordings files,
      CymbalDirectory cymbals,
      SoundLimits limits,
      Outbox outbox,
      Clock clock) {
    this.recordings = recordings;
    this.categories = categories;
    this.points = points;
    this.files = files;
    this.cymbals = cymbals;
    this.limits = limits;
    this.outbox = outbox;
    this.clock = clock;
  }

  /** Every cymbal of the collection, by name. */
  public List<Row> library() {
    List<UUID> ids = cymbals.inCollection().stream().map(CymbalReference::id).toList();
    Map<UUID, PhysicalFacts> facts = cymbals.physicalFacts(ids);
    Map<UUID, List<Recording>> all =
        existing(ids).stream().collect(Collectors.groupingBy(Recording::cymbalId));
    Map<String, List<CategoryUse>> uses = categories.uses();
    return ids.stream()
        .map(facts::get)
        .map(each ->
            row(each, active(uses, each.type()), all.getOrDefault(each.cymbal().id(), List.of())))
        .toList();
  }

  private static Row row(PhysicalFacts facts, List<CategoryUse> uses, List<Recording> own) {
    Set<UUID> live =
        own.stream().filter(Recording::live).map(Recording::categoryId).collect(Collectors.toSet());
    List<CategoryUse> required = uses.stream().filter(CategoryUse::required).toList();
    return new Row(
        facts.cymbal().id(),
        facts.cymbal().displayName(),
        facts.type(),
        facts.diameterInches(),
        Readiness.of(uses, own),
        required.size(),
        (int) required.stream().filter(use -> live.contains(use.category().id())).count(),
        (int) own.stream().filter(each -> each.status() == RecordingStatus.NEEDS_REVIEW).count());
  }

  public Profile profile(UUID cymbalId) {
    PhysicalFacts facts = facts(cymbalId);
    List<CategoryUse> uses = active(categories.uses(), facts.type());
    Map<UUID, Source> sources =
        files.of(List.of(cymbalId)).stream()
            .collect(Collectors.toMap(Source::mediaId, Function.identity()));
    List<Recording> own =
        recordings.of(List.of(cymbalId)).stream()
            .filter(each -> sources.containsKey(each.mediaId()))
            .toList();
    Set<UUID> assigned = own.stream().map(Recording::mediaId).collect(Collectors.toSet());
    Set<UUID> known = uses.stream().map(use -> use.category().id()).collect(Collectors.toSet());
    Map<UUID, StrikePoint> placed = points.of(cymbalId);
    Map<UUID, StrikePoint> struck = StrikePoint.of(uses, placed);
    Function<Recording, RecordingView> view = each -> view(each, sources.get(each.mediaId()));
    return new Profile(
        cymbalId,
        facts.type(),
        Readiness.of(uses, own),
        uses.stream()
            .map(use ->
                new Slot(
                    use.category().id(),
                    use.category().key(),
                    use.category().label(),
                    use.required(),
                    x(struck.get(use.category().id())),
                    y(struck.get(use.category().id())),
                    placed.containsKey(use.category().id()),
                    own.stream()
                        .filter(each -> each.categoryId().equals(use.category().id()))
                        .map(view)
                        .toList()))
            .toList(),
        own.stream().filter(each -> !known.contains(each.categoryId())).map(view).toList(),
        sources.values().stream()
            .filter(source -> !assigned.contains(source.mediaId()))
            .sorted(Comparator.comparing(Source::uploadedAt))
            .map(source ->
                new Unassigned(
                    source.mediaId(),
                    source.fileName(),
                    source.uploadedAt(),
                    files.linkToOriginal(source.mediaId())))
            .toList(),
        limits.mostSeconds(),
        limits.mostMegabytes());
  }

  private static Double x(StrikePoint point) {
    return point == null ? null : Double.valueOf(point.x());
  }

  private static Double y(StrikePoint point) {
    return point == null ? null : Double.valueOf(point.y());
  }

  /** Those that are left out go back to the usual points of the type. Visitors see it at once. */
  @Transactional
  public void strike(UUID cymbalId, Map<UUID, StrikePoint> wanted) {
    PhysicalFacts facts = facts(cymbalId);
    if (facts.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before changing it");
    }
    Set<UUID> struck =
        active(categories.uses(), facts.type()).stream()
            .filter(use -> use.x() != null)
            .map(use -> use.category().id())
            .collect(Collectors.toSet());
    if (!struck.containsAll(wanted.keySet())) {
      throw new RuleViolationException(
          "category_not_for_type", "This category doesn't belong to this type of cymbal");
    }
    points.replace(cymbalId, wanted);
  }

  /** Sending the same file again returns the recording that is already there. */
  @Transactional
  public UUID add(UUID cymbalId, UUID mediaId, UUID categoryId, Origin origin, String by) {
    PhysicalFacts facts = facts(cymbalId);
    if (facts.cymbal().archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before adding files");
    }
    Source source =
        files
            .source(mediaId)
            .filter(found -> found.cymbalId().equals(cymbalId))
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    if (source.sizeBytes() > limits.mostMegabytes() * 1_000_000L) {
      throw new RuleViolationException(
          "media_too_large", "The file can be at most " + limits.mostMegabytes() + " MB");
    }
    requireCategory(facts.type(), categoryId);
    Recording recording = Recording.of(cymbalId, categoryId, mediaId, origin, by, clock.instant());
    if (recordings.add(recording)) {
      outbox.add(SoundJob.TOPIC, recording.id());
      return recording.id();
    }
    return recordings.findByMedia(mediaId).orElseThrow().id();
  }

  @Transactional
  public void describe(UUID id, UUID categoryId, Origin said, long expectedVersion) {
    change(
        id,
        expectedVersion,
        recording -> {
          if (!categoryId.equals(recording.categoryId())) {
            requireCategory(facts(recording.cymbalId()).type(), categoryId);
          }
          recording.describe(categoryId, said);
        });
  }

  @Transactional
  public void again(UUID id, Double from, Double to, long expectedVersion) {
    change(
        id,
        expectedVersion,
        recording -> {
          recording.again(from, to, clock.instant());
          outbox.add(SoundJob.TOPIC, id);
        });
  }

  /** The one that was public for this category gives way in the same step. */
  @Transactional
  public void approve(UUID id, UUID takeId, String by, long expectedVersion) {
    change(
        id,
        expectedVersion,
        recording -> {
          recording.approve(takeId, by, clock.instant());
          recordings.of(List.of(recording.cymbalId())).stream()
              .filter(other -> other.live() && !other.id().equals(id))
              .filter(other -> other.categoryId().equals(recording.categoryId()))
              .forEach(other -> {
                other.supersede();
                recordings.save(other);
              });
        });
  }

  @Transactional
  public void reject(UUID id, String by, long expectedVersion) {
    change(id, expectedVersion, recording -> recording.reject(by, clock.instant()));
  }

  @Override
  public List<ApprovedSound> of(UUID cymbalId) {
    return approved(cymbalId).stream().map(Approved::sound).toList();
  }

  @Override
  public byte[] file(UUID cymbalId, UUID soundId) {
    Approved found =
        approved(cymbalId).stream()
            .filter(each -> each.sound().id().equals(soundId))
            .findFirst()
            .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
    Recording recording = found.recording();
    return files.readWorkFile(recording.mediaId(), recording.id(), SoundJob.file(soundId));
  }

  private record Approved(Recording recording, ApprovedSound sound) {}

  private List<Approved> approved(UUID cymbalId) {
    List<Recording> live = existing(List.of(cymbalId)).stream().filter(Recording::live).toList();
    if (live.isEmpty()) {
      return List.of();
    }
    List<Approved> found = new ArrayList<>();
    List<CategoryUse> uses = active(categories.uses(), facts(cymbalId).type());
    Map<UUID, StrikePoint> struck = StrikePoint.of(uses, points.of(cymbalId));
    for (CategoryUse use : uses) {
      live.stream()
          .filter(each -> each.categoryId().equals(use.category().id()))
          .findFirst()
          .ifPresent(recording -> {
            Take take = recording.approved().orElseThrow();
            found.add(
                new Approved(
                    recording,
                    new ApprovedSound(
                        take.id(),
                        use.category().key(),
                        use.category().label(),
                        x(struck.get(use.category().id())),
                        y(struck.get(use.category().id())),
                        take.result().seconds(),
                        take.result().peaks())));
          });
    }
    return found;
  }

  /** Those whose file was removed don't count any more. */
  private List<Recording> existing(Collection<UUID> cymbalIds) {
    List<Recording> all = recordings.of(cymbalIds);
    if (all.isEmpty()) {
      return all;
    }
    Set<UUID> present =
        files.of(cymbalIds).stream().map(Source::mediaId).collect(Collectors.toSet());
    return all.stream().filter(each -> present.contains(each.mediaId())).toList();
  }

  private static List<CategoryUse> active(Map<String, List<CategoryUse>> uses, String type) {
    return uses.getOrDefault(type, List.of()).stream().filter(CategoryUse::active).toList();
  }

  private void requireCategory(String type, UUID categoryId) {
    if (active(categories.uses(), type).stream()
        .noneMatch(use -> use.category().id().equals(categoryId))) {
      throw new RuleViolationException(
          "category_not_for_type", "This category doesn't belong to this type of cymbal");
    }
  }

  private RecordingView view(Recording recording, Source source) {
    Optional<Facts> facts = Optional.ofNullable(recording.facts());
    Origin origin = recording.origin();
    return new RecordingView(
        recording.id(),
        recording.categoryId(),
        source.fileName(),
        recording.status(),
        recording.failure(),
        recording.live(),
        origin.method(),
        origin.deviceLabel(),
        origin.microphone(),
        origin.audioInterface(),
        origin.notes(),
        facts.map(Facts::codec).orElse(null),
        facts.map(Facts::sampleRate).orElse(null),
        facts.map(Facts::bitDepth).orElse(null),
        facts.map(Facts::channels).orElse(null),
        facts.map(Facts::seconds).orElse(null),
        recording.createdAt(),
        recording.createdBy(),
        recording.decidedAt(),
        recording.decidedBy(),
        files.linkToOriginal(recording.mediaId()),
        recording.takes().reversed().stream()
            .filter(take -> take.result() != null)
            .map(take -> view(recording, take))
            .toList(),
        recording.version());
  }

  private TakeView view(Recording recording, Take take) {
    Result result = take.result();
    return new TakeView(
        take.id(),
        take.number(),
        take.createdAt(),
        take.id().equals(recording.approvedTake()),
        result.from(),
        result.to(),
        result.gainDb(),
        result.peakBefore(),
        result.peakAfter(),
        result.noiseDb(),
        result.flags(),
        result.seconds(),
        result.peaks(),
        result.sourcePeaks(),
        files.linkToWorkFile(recording.mediaId(), recording.id(), SoundJob.file(take.id())));
  }

  private PhysicalFacts facts(UUID cymbalId) {
    return Optional.ofNullable(cymbals.physicalFacts(List.of(cymbalId)).get(cymbalId))
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  private void change(UUID id, long expectedVersion, Consumer<Recording> change) {
    Recording recording =
        recordings
            .find(id)
            .orElseThrow(() -> new NotFoundException("recording_not_found", "Recording not found"));
    recording.requireVersion(expectedVersion);
    change.accept(recording);
    recordings.save(recording);
  }
}
