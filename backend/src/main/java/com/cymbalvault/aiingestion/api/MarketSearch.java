package com.cymbalvault.aiingestion.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Searches the web for what used cymbals are offered for in Mexico, and for what new ones cost when
 * there are too few used ones.
 */
public interface MarketSearch {

  record Model(
      String manufacturer,
      String productLine,
      String name,
      String type,
      BigDecimal diameterInches) {}

  /**
   * An offer in Mexican pesos, on a page that the search returned.
   *
   * @param grade its condition as far as the page tells, or null
   * @param sameModel false for one that is only similar
   * @param offered maker, model and size in the words of the page, or null
   * @param place the city or state, or null
   */
  record Offer(
      String title,
      String url,
      BigDecimal price,
      boolean used,
      String grade,
      boolean sameModel,
      String offered,
      String place) {}

  /** False until the owner has set up an account with the provider. */
  boolean available();

  /**
   * Takes up to some minutes. An exception means "try again later".
   *
   * @return empty when trying again would not help
   */
  Optional<List<Offer>> inMexico(Model model);
}
