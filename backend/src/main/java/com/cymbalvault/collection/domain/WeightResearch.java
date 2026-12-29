package com.cymbalvault.collection.domain;

import java.util.List;

/**
 * What a search on the web found out about a model.
 *
 * @param thickness what is stated there, or null
 * @param alloy what is stated there, or null
 */
public record WeightResearch(List<PublishedWeight> weights, Thickness thickness, String alloy) {

  public static final WeightResearch NOTHING = new WeightResearch(List.of(), null, null);

  /** Stated for the exact model and size by a maker, a shop or a seller. */
  public record PublishedWeight(int grams, String url) {}
}
