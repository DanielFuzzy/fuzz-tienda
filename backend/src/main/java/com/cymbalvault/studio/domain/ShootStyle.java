package com.cymbalvault.studio.domain;

/** The rooms a photoshoot can take place in. The light only decides where the shadow falls. */
public enum ShootStyle {
  DARK_PREMIUM(Light.LEFT),
  VINTAGE_STUDIO(Light.LEFT),
  CLEAN_STUDIO(Light.LEFT);

  private final Light light;

  ShootStyle(Light light) {
    this.light = light;
  }

  public Light light() {
    return light;
  }
}
