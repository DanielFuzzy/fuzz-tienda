package com.cymbalvault.sounds.domain;

/**
 * @param channels samples from -1 to 1, all of the same length
 */
public record Sound(float[][] channels, int rate) {

  public int length() {
    return channels[0].length;
  }

  public double seconds() {
    return (double) length() / rate;
  }
}
