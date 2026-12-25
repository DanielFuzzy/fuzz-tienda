package com.cymbalvault.studio.domain;

/** What a photo shows. Whole cymbals and close-ups are laid out differently. */
public enum StudioView {
  FRONT(true),
  ISOMETRIC(true),
  BACK(true),
  DETAIL_EDGE(false),
  DETAIL_SURFACE(false),
  DETAIL_LOGO(false),
  DETAIL_DEFECT(false);

  private final boolean whole;

  StudioView(boolean whole) {
    this.whole = whole;
  }

  public boolean whole() {
    return whole;
  }
}
