package com.cymbalvault.valuation.application;

import com.cymbalvault.acquisition.api.AcquisitionCosts;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.api.ListingEvidence;
import com.cymbalvault.valuation.application.ValuationViews.Comparison;
import com.cymbalvault.valuation.application.ValuationViews.CymbalValue;
import com.cymbalvault.valuation.application.ValuationViews.ReportingAmount;
import com.cymbalvault.valuation.application.ValuationViews.ReportingState;
import com.cymbalvault.valuation.application.ValuationViews.ValuationSummary;
import com.cymbalvault.valuation.application.ValuationViews.ValuationView;
import com.cymbalvault.valuation.domain.Conversion;
import com.cymbalvault.valuation.domain.MarketListing;
import com.cymbalvault.valuation.domain.Valuation;
import com.cymbalvault.valuation.domain.ValuationRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads everything and adds it up here. A personal collection has hundreds of records at most. */
@Service
@Transactional(readOnly = true)
public class ValuationQueries implements ListingEvidence {

  private final ValuationRepository valuations;
  private final CymbalDirectory cymbals;
  private final AcquisitionCosts costs;
  private final ReportingCurrency reporting;

  ValuationQueries(
      ValuationRepository valuations,
      CymbalDirectory cymbals,
      AcquisitionCosts costs,
      ReportingCurrency reporting) {
    this.valuations = valuations;
    this.cymbals = cymbals;
    this.costs = costs;
    this.reporting = reporting;
  }

  /** Latest estimate first. */
  public List<ValuationView> ofCymbal(UUID cymbalId) {
    Function<Valuation, ValuationView> view = viewer(reporting.current().orElse(null));
    return valuations.findAll().stream()
        .filter(each -> each.cymbalId().equals(cymbalId))
        .map(view)
        .toList();
  }

  @Override
  public List<Listing> listingsFor(Collection<UUID> cymbalIds) {
    return valuations.findAll().stream()
        .filter(each -> cymbalIds.contains(each.cymbalId()))
        .flatMap(each -> each.details().listings().stream())
        .map(each ->
            new Listing(
                each.title(),
                each.url(),
                each.kind() == MarketListing.Kind.SOLD,
                each.price(),
                each.seenOn()))
        .toList();
  }

  public ValuationSummary summary() {
    String currency = reporting.current().orElse(null);
    Function<Valuation, ValuationView> view = viewer(currency);
    Map<UUID, Money> paid = costs.inReportingCurrency();
    List<CymbalReference> inCollection = cymbals.inCollection();
    Map<UUID, Valuation> latest = new HashMap<>();
    valuations.findAll().forEach(each -> latest.putIfAbsent(each.cymbalId(), each));

    List<CymbalValue> values =
        inCollection.stream()
            .filter(each -> latest.containsKey(each.id()))
            .map(each ->
                new CymbalValue(each, view.apply(latest.get(each.id())), paid.get(each.id())))
            .toList();
    List<CymbalValue> counted =
        values.stream().filter(each -> each.latest().reporting().amount() != null).toList();
    List<CymbalValue> comparable = counted.stream().filter(each -> each.paid() != null).toList();
    return new ValuationSummary(
        currency,
        currency == null ? null : sum(counted, ValuationQueries::estimate),
        counted.size(),
        inCollection.size(),
        currency == null ? 0 : values.size() - counted.size(),
        currency == null
            ? null
            : new Comparison(
                comparable.size(),
                sum(comparable, CymbalValue::paid),
                sum(comparable, ValuationQueries::estimate)),
        values,
        inCollection.stream().filter(each -> !latest.containsKey(each.id())).toList());
  }

  private static Money estimate(CymbalValue value) {
    return value.latest().reporting().amount();
  }

  private static BigDecimal sum(List<CymbalValue> values, Function<CymbalValue, Money> figure) {
    return values.stream().map(figure).map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private Function<Valuation, ValuationView> viewer(String currency) {
    Map<UUID, Conversion> conversions =
        currency == null ? Map.of() : valuations.conversionsInto(currency);
    return each ->
        new ValuationView(
            each.id(),
            each.details().amount(),
            each.details().valuedOn(),
            each.details().method(),
            each.details().confidence(),
            each.details().listings(),
            each.details().notes(),
            reportingAmount(each.details().amount(), currency, conversions.get(each.id())));
  }

  private static ReportingAmount reportingAmount(
      Money amount, String currency, Conversion conversion) {
    if (currency == null) {
      return new ReportingAmount(ReportingState.NONE, null, null, null, null, null);
    }
    if (amount.currency().equals(currency)) {
      return new ReportingAmount(ReportingState.ORIGINAL, amount, null, null, null, null);
    }
    if (conversion == null) {
      return new ReportingAmount(ReportingState.WAITING, null, null, null, null, null);
    }
    return new ReportingAmount(
        conversion.succeeded() ? ReportingState.CONVERTED : ReportingState.UNAVAILABLE,
        conversion.result(),
        conversion.rate(),
        conversion.rateDate(),
        conversion.rateSource(),
        conversion.problem());
  }
}
