package com.cymbalvault.studio.domain;

import java.util.Arrays;
import java.util.List;

/** What kind of picture a photo becomes. It decides which backgrounds and rules apply. */
public enum Profile {
  SINGLE_CYMBAL(true),
  /** Two hi-hats in one photo, one partly behind the other. Always treated as one object. */
  HI_HAT_PAIR_OVERLAPPED(true),
  /** Close-ups keep their framing, so that damage stays exactly where it was seen. */
  DETAIL(false);

  private final boolean whole;

  Profile(boolean whole) {
    this.whole = whole;
  }

  public boolean whole() {
    return whole;
  }

  public List<StudioView> views() {
    return Arrays.stream(StudioView.values()).filter(view -> view.whole() == whole).toList();
  }
}
