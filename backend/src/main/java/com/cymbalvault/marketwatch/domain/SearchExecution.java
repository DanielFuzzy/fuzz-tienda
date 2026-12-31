package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One attempt to search, with what it found. The error is a code and a sentence of our own, never
 * text of the provider, which could hold a key or anything else.
 *
 * @param newOffers offers this run saw first
 * @param duplicates items that came twice in this run
 * @param rejected items the provider returned that don't meet the criteria
 * @param quotaRemaining what the provider said is left, or null when it doesn't say
 * @param criteriaNotes criteria the provider could only approximate or not use
 */
public record SearchExecution(
    UUID id,
    UUID subscriptionId,
    UUID definitionId,
    String provider,
    String marketplace,
    ExecutionTrigger trigger,
    ExecutionStatus status,
    Instant queuedAt,
    Instant startedAt,
    Instant finishedAt,
    int attempts,
    Counts counts,
    Integer quotaRemaining,
    String errorCode,
    String errorDetail,
    Instant retryAt,
    List<String> criteriaNotes) {

  public record Counts(
      int pages,
      int found,
      int newOffers,
      int updatedOffers,
      int duplicates,
      int rejected,
      int calls) {

    public static final Counts NONE = new Counts(0, 0, 0, 0, 0, 0, 0);

    public Counts plus(Counts more) {
      return new Counts(
          pages + more.pages,
          found + more.found,
          newOffers + more.newOffers,
          updatedOffers + more.updatedOffers,
          duplicates + more.duplicates,
          rejected + more.rejected,
          calls + more.calls);
    }

    public Counts withNewOffers(int count) {
      return new Counts(pages, found, count, updatedOffers, duplicates, rejected, calls);
    }
  }

  public SearchExecution {
    criteriaNotes = criteriaNotes == null ? List.of() : List.copyOf(criteriaNotes);
    counts = counts == null ? Counts.NONE : counts;
  }

  public static SearchExecution queue(
      SearchSubscription subscription, ExecutionTrigger trigger, Instant now) {
    return new SearchExecution(
        UUID.randomUUID(),
        subscription.id(),
        subscription.definitionId(),
        subscription.provider(),
        subscription.marketplace(),
        trigger,
        ExecutionStatus.QUEUED,
        now,
        null,
        null,
        0,
        Counts.NONE,
        null,
        null,
        null,
        null,
        List.of());
  }

  /** Each attempt counts again from zero, so that a retry doesn't count twice. */
  public SearchExecution start(List<String> notes, Instant now) {
    return new SearchExecution(
        id,
        subscriptionId,
        definitionId,
        provider,
        marketplace,
        trigger,
        ExecutionStatus.RUNNING,
        queuedAt,
        startedAt == null ? now : startedAt,
        null,
        attempts + 1,
        Counts.NONE,
        null,
        null,
        null,
        null,
        notes);
  }

  public SearchExecution progress(Counts more, Integer remaining) {
    return new SearchExecution(
        id,
        subscriptionId,
        definitionId,
        provider,
        marketplace,
        trigger,
        status,
        queuedAt,
        startedAt,
        finishedAt,
        attempts,
        counts.plus(more),
        remaining == null ? quotaRemaining : remaining,
        errorCode,
        errorDetail,
        retryAt,
        criteriaNotes);
  }

  public SearchExecution finish(
      ExecutionStatus end, int newOffers, String code, String detail, Instant now) {
    return end(end, counts.withNewOffers(newOffers), code, detail, null, now);
  }

  public SearchExecution retrying(String code, String detail, Instant retry) {
    return end(ExecutionStatus.RETRYING, counts, code, detail, retry, null);
  }

  public SearchExecution skip(String code, String detail, Instant now) {
    return end(ExecutionStatus.SKIPPED, counts, code, detail, null, now);
  }

  private SearchExecution end(
      ExecutionStatus end, Counts total, String code, String detail, Instant retry, Instant now) {
    return new SearchExecution(
        id,
        subscriptionId,
        definitionId,
        provider,
        marketplace,
        trigger,
        end,
        queuedAt,
        startedAt,
        now,
        attempts,
        total,
        quotaRemaining,
        code,
        Text.shortened(detail, 300),
        retry,
        criteriaNotes);
  }
}
