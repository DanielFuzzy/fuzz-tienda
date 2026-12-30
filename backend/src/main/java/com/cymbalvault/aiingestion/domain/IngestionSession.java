package com.cymbalvault.aiingestion.domain;

import com.cymbalvault.aiingestion.api.IngestionAnalysisCompleted;
import com.cymbalvault.aiingestion.api.IngestionAnalysisCompleted.Likely;
import com.cymbalvault.aiingestion.api.IngestionConfirmed;
import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A cymbal on its way into the collection: files, pasted text and suggestions. Only the owner's
 * confirmation ends it with a registered cymbal. It also works without any analysis.
 */
public final class IngestionSession extends AggregateRoot {

  private final UUID id;
  private final Instant createdAt;
  private final long version;

  private SessionStatus status;
  private String sourceText;
  private String note;
  private OwnerLanguage language;
  private String failure;
  private String analyzedBy;
  private UUID cymbalId;
  private List<Proposal> proposals;

  /** For the repository. New sessions come from {@link #start}. */
  public IngestionSession(
      UUID id,
      SessionStatus status,
      String sourceText,
      String note,
      OwnerLanguage language,
      String failure,
      String analyzedBy,
      Instant createdAt,
      UUID cymbalId,
      List<Proposal> proposals,
      long version) {
    this.id = id;
    this.status = status;
    this.sourceText = sourceText;
    this.note = note;
    this.language = language;
    this.failure = failure;
    this.analyzedBy = analyzedBy;
    this.createdAt = createdAt;
    this.cymbalId = cymbalId;
    this.proposals = List.copyOf(proposals);
    this.version = version;
  }

  public static IngestionSession start(Instant now) {
    return new IngestionSession(
        UUID.randomUUID(),
        SessionStatus.OPEN,
        null,
        null,
        OwnerLanguage.ENGLISH,
        null,
        null,
        now,
        null,
        List.of(),
        0);
  }

  /** The draft gets the id of the group of photos it is made from. */
  public static IngestionSession startFromGroup(UUID groupId, OwnerLanguage language, Instant now) {
    return new IngestionSession(
        groupId, SessionStatus.OPEN, null, null, language, null, null, now, null, List.of(), 0);
  }

  /** The draft gets the id of the email. Nobody has asked for an analysis yet. */
  public static IngestionSession startFromEmail(
      UUID emailId, String text, OwnerLanguage language, Instant now) {
    return new IngestionSession(
        emailId,
        SessionStatus.OPEN,
        Text.optional(text, "Email text", 10_000),
        null,
        language,
        null,
        null,
        now,
        null,
        List.of(),
        0);
  }

  public void requireAcceptsFiles() {
    requireUnfinished();
    requireNotAnalyzing();
  }

  /** Earlier suggestions are replaced once new ones arrive. */
  public void startAnalysis(String text, OwnerLanguage answerIn) {
    requireUnfinished();
    requireNotAnalyzing();
    sourceText = Text.optional(text, "Listing text", 10_000);
    language = answerIn;
    status = SessionStatus.ANALYZING;
    failure = null;
  }

  /** The owner says what is wrong with the suggestions. Later notes are added to earlier ones. */
  public void correct(String remark, OwnerLanguage answerIn) {
    String added = Text.required(remark, "Note", 4_000);
    startAnalysis(sourceText, answerIn);
    note = Text.required(note == null ? added : note + "\n" + added, "All notes together", 8_000);
  }

  public void completeAnalysis(List<Proposal> found, String analyst, Instant now) {
    requireAnalyzing();
    proposals = List.copyOf(found);
    analyzedBy = analyst;
    status = SessionStatus.ANALYZED;
    raise(new IngestionAnalysisCompleted(UUID.randomUUID(), now, id, found.size(), likely()));
  }

  private Likely likely() {
    return new Likely(
        proposed(ProposedField.MANUFACTURER),
        proposed(ProposedField.PRODUCT_LINE),
        proposed(ProposedField.MODEL_NAME),
        proposed(ProposedField.TYPE),
        proposed(ProposedField.DIAMETER_INCHES),
        proposed(ProposedField.CONDITION_GRADE),
        (int) proposals.stream().filter(each -> each.field() == ProposedField.DEFECT).count(),
        proposed(ProposedField.ACQUIRED_ON),
        proposed(ProposedField.CURRENCY),
        proposed(ProposedField.PRICE),
        proposed(ProposedField.SHIPPING),
        proposed(ProposedField.FEES_AND_TAXES));
  }

  public void failAnalysis(String reason) {
    requireAnalyzing();
    status = proposals.isEmpty() ? SessionStatus.OPEN : SessionStatus.ANALYZED;
    failure = reason;
  }

  /**
   * The owner has registered the cymbal. Values are keyed by proposal: null means not used, and
   * proposals without an entry stay marked as never reviewed.
   */
  public void confirm(UUID registeredCymbalId, Map<UUID, String> finalValues, Instant now) {
    requireUnfinished();
    proposals =
        proposals.stream()
            .map(each ->
                finalValues.containsKey(each.id())
                    ? each.reviewed(finalValues.get(each.id()))
                    : each)
            .toList();
    cymbalId = registeredCymbalId;
    status = SessionStatus.CONFIRMED;
    raise(new IngestionConfirmed(UUID.randomUUID(), now, id, registeredCymbalId));
  }

  public void discard() {
    requireUnfinished();
    status = SessionStatus.DISCARDED;
  }

  public boolean isFinished() {
    return status == SessionStatus.CONFIRMED || status == SessionStatus.DISCARDED;
  }

  public void requireUnfinished() {
    if (isFinished()) {
      throw new ConflictException(
          "ingestion_finished",
          status == SessionStatus.CONFIRMED
              ? "This cymbal is already registered"
              : "This draft was discarded");
    }
  }

  private void requireNotAnalyzing() {
    if (status == SessionStatus.ANALYZING) {
      throw new ConflictException("analysis_running", "Wait until the analysis has finished");
    }
  }

  private void requireAnalyzing() {
    if (status != SessionStatus.ANALYZING) {
      throw new ConflictException("analysis_not_running", "No analysis is running");
    }
  }

  public UUID id() {
    return id;
  }

  public SessionStatus status() {
    return status;
  }

  public String sourceText() {
    return sourceText;
  }

  /** What the owner said about earlier suggestions, or null. */
  public String note() {
    return note;
  }

  public OwnerLanguage language() {
    return language;
  }

  public String failure() {
    return failure;
  }

  public String analyzedBy() {
    return analyzedBy;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public UUID cymbalId() {
    return cymbalId;
  }

  public List<Proposal> proposals() {
    return proposals;
  }

  /** The clearest suggestion for a field, or null. */
  public String proposed(ProposedField field) {
    return proposals.stream()
        .filter(each -> each.field() == field)
        .min(Comparator.comparing(Proposal::confidence))
        .map(Proposal::value)
        .orElse(null);
  }

  public long version() {
    return version;
  }
}
