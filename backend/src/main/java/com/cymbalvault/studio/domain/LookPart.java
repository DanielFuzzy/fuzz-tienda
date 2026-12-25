package com.cymbalvault.studio.domain;

/** What all studio pictures share. */
public enum LookPart {
  /** The studio seen straight on. */
  STRAIGHT(true),
  /** The studio seen from an angle. Without it, the straight one is used. */
  ANGLED(true),
  /** Goes on a white panel in the lower right corner. */
  LOGO(false);

  private final boolean background;

  LookPart(boolean background) {
    this.background = background;
  }

  public boolean background() {
    return background;
  }
}
