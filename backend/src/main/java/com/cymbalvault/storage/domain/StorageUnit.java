package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.AggregateRoot;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.storage.api.CymbalMoved;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A case, bag or rack with its stacks. It guards every limit and the order of each stack, and only
 * records moves the owner has really made.
 */
public final class StorageUnit extends AggregateRoot {

  private final UUID id;
  private final Long version;
  private final List<Stack> stacks;
  private UnitDetails details;

  private StorageUnit(UUID id, UnitDetails details, List<Stack> stacks, Long version) {
    this.id = id;
    this.details = details;
    this.stacks = new ArrayList<>(stacks);
    this.version = version;
  }

  public static StorageUnit create(UnitDetails details) {
    return new StorageUnit(UUID.randomUUID(), details, List.of(), null);
  }

  /** Rebuilds a stored unit without raising events. */
  public static StorageUnit reconstitute(
      UUID id, UnitDetails details, List<Stack> stacks, long version) {
    return new StorageUnit(id, details, stacks, version);
  }

  /** Rejects a change based on an outdated picture of this unit. */
  public void requireVersion(long expected) {
    if (version == null || version != expected) {
      throw new ConflictException(
          "stale_version", "This storage unit was changed in the meantime. Reload and try again");
    }
  }

  /** The facts must cover every cymbal in this unit. */
  public void change(UnitDetails changed, Map<UUID, CymbalFacts> facts) {
    if (changed.maxWeightGrams() != null && knownWeight(facts, null) > changed.maxWeightGrams()) {
      throw new RuleViolationException(
          "weight_limit_exceeded", "The cymbals in this unit already weigh more than that");
    }
    details = changed;
  }

  public UUID addStack(StackSettings settings) {
    requireFreeName(settings.name(), null);
    Stack stack = new Stack(UUID.randomUUID(), settings, List.of());
    stacks.add(stack);
    return stack.id();
  }

  /** Limits cannot be tightened below what the stack already holds. */
  public void changeStack(UUID stackId, StackSettings settings, Map<UUID, CymbalFacts> facts) {
    Stack stack = stack(stackId);
    requireFreeName(settings.name(), stackId);
    boolean everythingFits =
        stack.cymbals().size() <= settings.maxCymbals()
            && stack.cymbals().stream()
                .map(facts::get)
                .filter(Objects::nonNull)
                .allMatch(cymbal -> settings.obstacleTo(cymbal).isEmpty());
    if (!everythingFits) {
      throw new RuleViolationException(
          "stack_contents_do_not_fit",
          "Cymbals in this stack would not fit those limits. Move them first");
    }
    replace(stack.with(settings));
  }

  public void removeStack(UUID stackId) {
    if (!stack(stackId).cymbals().isEmpty()) {
      throw new ConflictException("stack_not_empty", "Take the cymbals out of this stack first");
    }
    stacks.removeIf(stack -> stack.id().equals(stackId));
  }

  public void requireEmpty() {
    if (stacks.stream().anyMatch(stack -> !stack.cymbals().isEmpty())) {
      throw new ConflictException("unit_not_empty", "Take the cymbals out of this unit first");
    }
  }

  /** Why the cymbal cannot be put in the stack now. A cymbal already there does not count twice. */
  public Optional<Obstacle> obstacleTo(
      CymbalFacts cymbal, UUID stackId, Map<UUID, CymbalFacts> facts) {
    Stack stack = stack(stackId);
    if (stack.cymbals().contains(cymbal.id())) {
      return Optional.empty();
    }
    Optional<Obstacle> misfit = stack.settings().obstacleTo(cymbal);
    if (misfit.isPresent()) {
      return misfit;
    }
    if (stack.isFull()) {
      return Optional.of(new Obstacle("stack_full", "This stack is full"));
    }
    Integer limit = details.maxWeightGrams();
    if (limit != null
        && cymbal.weightGrams() != null
        && knownWeight(facts, cymbal.id()) + cymbal.weightGrams() > limit) {
      return Optional.of(
          new Obstacle("unit_too_heavy", "It would exceed the weight limit of this unit"));
    }
    return Optional.empty();
  }

  /**
   * Records that the cymbal now lies at a position, counted from 0 at the bottom after it has left
   * its old place. If it comes from another unit, take it out there first.
   */
  public void place(
      CymbalFacts cymbal,
      UUID stackId,
      int position,
      UUID fromOtherUnit,
      Map<UUID, CymbalFacts> facts,
      Instant now) {
    obstacleTo(cymbal, stackId, facts)
        .ifPresent(obstacle -> {
          throw new RuleViolationException(obstacle.code(), obstacle.message());
        });
    UUID from = stackOf(cymbal.id()).map(Stack::id).orElse(fromOtherUnit);
    List<UUID> order = new ArrayList<>(stack(stackId).cymbals());
    int before = order.indexOf(cymbal.id());
    order.remove(cymbal.id());
    if (position < 0 || position > order.size()) {
      throw new RuleViolationException("position_invalid", "That position is not in the stack");
    }
    if (before == position) {
      return;
    }
    lift(cymbal.id());
    order.add(position, cymbal.id());
    replace(stack(stackId).with(order));
    raise(new CymbalMoved(UUID.randomUUID(), now, cymbal.id(), from, stackId, position));
  }

  /** Records that the cymbal was taken out and is not stored any more. */
  public void takeOut(UUID cymbalId, Instant now) {
    UUID from = lift(cymbalId);
    raise(new CymbalMoved(UUID.randomUUID(), now, cymbalId, from, null, null));
  }

  /** Removes the cymbal on its way to another unit, which reports the move. */
  public UUID handOver(UUID cymbalId) {
    return lift(cymbalId);
  }

  private UUID lift(UUID cymbalId) {
    return stackOf(cymbalId)
        .map(stack -> {
          replace(stack.with(stack.cymbals().stream().filter(id -> !id.equals(cymbalId)).toList()));
          return stack.id();
        })
        .orElse(null);
  }

  private int knownWeight(Map<UUID, CymbalFacts> facts, UUID except) {
    return stacks.stream()
        .flatMap(stack -> stack.cymbals().stream())
        .filter(cymbal -> !cymbal.equals(except))
        .map(facts::get)
        .filter(cymbal -> cymbal != null && cymbal.weightGrams() != null)
        .mapToInt(CymbalFacts::weightGrams)
        .sum();
  }

  private void requireFreeName(String name, UUID except) {
    if (stacks.stream()
        .anyMatch(stack ->
            !stack.id().equals(except) && stack.settings().name().equalsIgnoreCase(name))) {
      throw new ConflictException("stack_exists", "This unit already has a stack with that name");
    }
  }

  private void replace(Stack changed) {
    stacks.replaceAll(stack -> stack.id().equals(changed.id()) ? changed : stack);
  }

  public Stack stack(UUID stackId) {
    return stacks.stream()
        .filter(stack -> stack.id().equals(stackId))
        .findFirst()
        .orElseThrow(() -> new NotFoundException("stack_not_found", "Stack not found"));
  }

  public Optional<Stack> stackOf(UUID cymbalId) {
    return stacks.stream().filter(stack -> stack.cymbals().contains(cymbalId)).findFirst();
  }

  public UUID id() {
    return id;
  }

  public UnitDetails details() {
    return details;
  }

  public List<Stack> stacks() {
    return List.copyOf(stacks);
  }

  /** Null until the unit has been stored once. */
  public Long version() {
    return version;
  }
}
