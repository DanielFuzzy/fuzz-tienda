package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.studio.api.ScenePainter;

/** For providers that don't make pictures. The owner uses rooms that already exist. */
record NoPainter(String provider) implements ScenePainter {

  @Override
  public boolean available() {
    return false;
  }

  @Override
  public String model() {
    return null;
  }

  @Override
  public Painted paint(String description) {
    throw new PaintingImpossibleException("Painting rooms is not set up");
  }
}
