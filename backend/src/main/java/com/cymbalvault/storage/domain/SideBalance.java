package com.cymbalvault.storage.domain;

import java.util.Map;
import java.util.UUID;

/** C1 to C4 against C5 to C8 of one drawer. Weights count only if all of them are known. */
public record SideBalance(Load left, Load right, State state, boolean byWeight) {

  public enum State {
    EMPTY,
    BALANCED,
    LEFT_HEAVIER,
    RIGHT_HEAVIER
  }

  /** Up to a fifth of the total is not worth a remark. */
  private static final double TOLERANCE = 0.2;

  public static SideBalance of(StorageDrawer drawer, Map<UUID, CymbalFacts> facts) {
    Load left = Load.NONE;
    Load right = Load.NONE;
    for (StorageCompartment compartment : drawer.compartments()) {
      Load load = StorageDrawer.load(compartment, facts);
      if (compartment.isLeft()) {
        left = left.plus(load);
      } else {
        right = right.plus(load);
      }
    }
    boolean byWeight = left.unknown() + right.unknown() == 0;
    double onTheLeft = byWeight ? left.bestGuessGrams() : left.cymbals();
    double onTheRight = byWeight ? right.bestGuessGrams() : right.cymbals();
    double total = onTheLeft + onTheRight;
    State state;
    if (total == 0) {
      state = State.EMPTY;
    } else if (Math.abs(onTheLeft - onTheRight) <= TOLERANCE * total) {
      state = State.BALANCED;
    } else {
      state = onTheLeft > onTheRight ? State.LEFT_HEAVIER : State.RIGHT_HEAVIER;
    }
    return new SideBalance(left, right, state, byWeight);
  }
}
