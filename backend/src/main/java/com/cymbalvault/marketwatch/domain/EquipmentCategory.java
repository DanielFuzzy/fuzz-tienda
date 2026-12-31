package com.cymbalvault.marketwatch.domain;

/**
 * Kinds of musical equipment that can be searched for. Independent of the cymbals of the vault, so
 * a search for a guitar never touches the collection.
 */
public enum EquipmentCategory {
  CYMBALS("cymbal"),
  DRUMS("drum"),
  PERCUSSION("percussion"),
  ELECTRIC_GUITARS("electric guitar"),
  ACOUSTIC_GUITARS("acoustic guitar"),
  BASSES("bass guitar"),
  PEDALS("effects pedal"),
  AMPLIFIERS("amplifier"),
  MICROPHONES("microphone"),
  AUDIO_INTERFACES("audio interface"),
  STUDIO_MONITORS("studio monitor"),
  KEYBOARDS("keyboard"),
  SYNTHESIZERS("synthesizer"),
  OTHER(null);

  private final String word;

  EquipmentCategory(String word) {
    this.word = word;
  }

  /** An English word that a marketplace can search for, or null when there is none. */
  public String word() {
    return word;
  }
}
