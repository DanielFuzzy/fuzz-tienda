package com.cymbalvault.shared.domain;

/** Reads a named choice that another module handed over as text. */
public final class Choice {

  private Choice() {}

  public static <E extends Enum<E>> E of(Class<E> type, String name, String field) {
    if (name != null) {
      for (E choice : type.getEnumConstants()) {
        if (choice.name().equals(name)) {
          return choice;
        }
      }
    }
    throw new RuleViolationException("choice_unknown", "Choose a valid value for: " + field);
  }
}
