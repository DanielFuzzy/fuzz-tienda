package com.cymbalvault.pricing.application;

import com.cymbalvault.aiingestion.api.MarketSearch;
import com.cymbalvault.aiingestion.api.MarketSearch.Model;
import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.pricing.domain.MarketSearchRepository;
import com.cymbalvault.pricing.domain.MarketSearchRun;
import com.cymbalvault.shared.application.OutboxHandler;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Searches without holding a database connection, because that takes a while. */
@Component
class MarketSearchJob implements OutboxHandler {

  private static final Logger log = LoggerFactory.getLogger(MarketSearchJob.class);

  private final MarketSearchRepository searches;
  private final MarketResearch research;
  private final CymbalDescriptions descriptions;
  private final MarketSearch web;

  MarketSearchJob(
      MarketSearchRepository searches,
      MarketResearch research,
      CymbalDescriptions descriptions,
      MarketSearch web) {
    this.searches = searches;
    this.research = research;
    this.descriptions = descriptions;
    this.web = web;
  }

  @Override
  public String topic() {
    return MarketResearch.TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.WAITING;
  }

  @Override
  public void handle(UUID searchId) {
    MarketSearchRun search = searches.find(searchId).orElse(null);
    if (search == null || !search.running()) {
      return;
    }
    descriptions
        .describe(search.cymbalId())
        .map(each ->
            new Model(
                each.manufacturer(),
                each.productLine(),
                each.model(),
                each.type(),
                each.diameterInches()))
        .flatMap(web::inMexico)
        .ifPresentOrElse(found -> research.finish(search, found), () -> research.fail(searchId));
  }

  @Override
  public void giveUp(UUID searchId) {
    log.warn("Gave up searching the market, search {}", searchId);
    research.fail(searchId);
  }
}
