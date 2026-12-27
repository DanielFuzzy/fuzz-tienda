package com.cymbalvault.studio.domain;

/** Where the light of a background comes from. The shadow falls to the other side. */
public enum Light {
  LEFT(1),
  ABOVE(0),
  RIGHT(-1);

  private final int shadow;

  Light(int shadow) {
    this.shadow = shadow;
  }

  /** 1 when the shadow falls to the right, -1 when it falls to the left. */
  public int shadow() {
    return shadow;
  }
}
