package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.api.AcquisitionCosts;
import com.cymbalvault.acquisition.application.AcquisitionViews.AcquisitionSummary;
import com.cymbalvault.acquisition.application.AcquisitionViews.AcquisitionView;
import com.cymbalvault.acquisition.application.AcquisitionViews.CurrencyTotal;
import com.cymbalvault.acquisition.application.AcquisitionViews.DeliveryView;
import com.cymbalvault.acquisition.application.AcquisitionViews.ReportingAmount;
import com.cymbalvault.acquisition.application.AcquisitionViews.ReportingState;
import com.cymbalvault.acquisition.application.AcquisitionViews.YearTotal;
import com.cymbalvault.acquisition.domain.Acquisition;
import com.cymbalvault.acquisition.domain.AcquisitionDetails;
import com.cymbalvault.acquisition.domain.AcquisitionRepository;
import com.cymbalvault.acquisition.domain.Conversion;
import com.cymbalvault.acquisition.domain.Delivery;
import com.cymbalvault.acquisition.domain.DeliveryRepository;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads everything and adds it up here. A personal collection has hundreds of records at most. */
@Service
@Transactional(readOnly = true)
public class AcquisitionQueries implements AcquisitionCosts {

  private final AcquisitionRepository acquisitions;
  private final DeliveryRepository deliveries;
  private final CymbalDirectory cymbals;
  private final ReportingCurrency reporting;

  AcquisitionQueries(
      AcquisitionRepository acquisitions,
      DeliveryRepository deliveries,
      CymbalDirectory cymbals,
      ReportingCurrency reporting) {
    this.acquisitions = acquisitions;
    this.deliveries = deliveries;
    this.cymbals = cymbals;
    this.reporting = reporting;
  }

  /** Most recently acquired first. */
  public List<AcquisitionView> all() {
    return views(acquisitions.findAll());
  }

  public List<AcquisitionView> ofCymbal(UUID cymbalId) {
    return views(
        acquisitions.findAll().stream().filter(each -> each.cymbalId().equals(cymbalId)).toList());
  }

  public AcquisitionSummary summary() {
    String currency = reporting.current().orElse(null);
    List<AcquisitionView> all = all();
    List<CymbalReference> inCollection = cymbals.inCollection();
    List<AcquisitionView> counted =
        all.stream().filter(each -> each.reporting().amount() != null).toList();
    List<AcquisitionView> countedHere =
        counted.stream().filter(each -> !each.cymbal().archived()).toList();
    Set<UUID> recorded = all.stream().map(each -> each.cymbal().id()).collect(Collectors.toSet());
    return new AcquisitionSummary(
        currency,
        currency == null ? null : sum(countedHere),
        (int) countedHere.stream().map(each -> each.cymbal().id()).distinct().count(),
        inCollection.size(),
        byYear(counted),
        byCurrency(all),
        currency == null
            ? 0
            : (int)
                all.stream()
                    .filter(each -> each.total() != null && each.reporting().amount() == null)
                    .count(),
        inCollection.stream().filter(each -> !recorded.contains(each.id())).toList());
  }

  @Override
  public Map<UUID, Money> inReportingCurrency() {
    Map<UUID, List<AcquisitionView>> byCymbal =
        all().stream().collect(Collectors.groupingBy(each -> each.cymbal().id()));
    return byCymbal.entrySet().stream()
        .filter(
            entry -> entry.getValue().stream().allMatch(each -> each.reporting().amount() != null))
        .collect(
            Collectors.toMap(
                Map.Entry::getKey,
                entry ->
                    new Money(
                        sum(entry.getValue()),
                        entry.getValue().getFirst().reporting().amount().currency())));
  }

  @Override
  public List<Purchase> purchasesOf(UUID cymbalId, String currency) {
    Map<UUID, Conversion> conversions = acquisitions.conversionsInto(currency);
    return acquisitions.findAll().stream()
        .filter(each -> each.cymbalId().equals(cymbalId))
        .map(each -> purchase(each, conversions.get(each.id())))
        .toList();
  }

  private static Purchase purchase(Acquisition acquisition, Conversion conversion) {
    AcquisitionDetails details = acquisition.details();
    Conversion known =
        conversion != null && conversion.succeeded() && acquisition.matches(conversion)
            ? conversion
            : null;
    return new Purchase(
        details.acquiredOn(),
        details.cost().total().orElse(null),
        details.cost().price() != null
            && details.cost().shipping() != null
            && details.cost().feesAndTaxes() != null,
        known == null ? null : known.result(),
        known == null ? null : known.rate(),
        known == null ? null : known.rateDate(),
        known == null ? null : known.rateSource());
  }

  private static List<YearTotal> byYear(List<AcquisitionView> counted) {
    // Newest first, purchases without a date last.
    Map<Integer, List<AcquisitionView>> years =
        new TreeMap<>(Comparator.nullsLast(Comparator.reverseOrder()));
    counted.forEach(each ->
        years
            .computeIfAbsent(
                each.acquiredOn() == null ? null : each.acquiredOn().getYear(),
                _ -> new ArrayList<>())
            .add(each));
    return years.entrySet().stream()
        .map(year -> new YearTotal(year.getKey(), sum(year.getValue())))
        .toList();
  }

  private static List<CurrencyTotal> byCurrency(List<AcquisitionView> all) {
    Map<String, List<Money>> totals =
        all.stream()
            .filter(each -> each.total() != null)
            .map(AcquisitionView::total)
            .collect(Collectors.groupingBy(Money::currency, TreeMap::new, Collectors.toList()));
    return totals.entrySet().stream()
        .map(entry ->
            new CurrencyTotal(
                new Money(
                    entry.getValue().stream()
                        .map(Money::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                    entry.getKey()),
                entry.getValue().size()))
        .toList();
  }

  private static BigDecimal sum(List<AcquisitionView> counted) {
    return counted.stream()
        .map(each -> each.reporting().amount().amount())
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private List<AcquisitionView> views(List<Acquisition> found) {
    String currency = reporting.current().orElse(null);
    Map<UUID, Conversion> conversions =
        currency == null ? Map.of() : acquisitions.conversionsInto(currency);
    Map<UUID, CymbalReference> names =
        cymbals.findAll(found.stream().map(Acquisition::cymbalId).distinct().toList());
    Map<UUID, Delivery> ways =
        deliveries.findAll().stream()
            .collect(Collectors.toMap(Delivery::acquisitionId, Function.identity()));
    return found.stream()
        .map(each ->
            view(
                each,
                names.get(each.cymbalId()),
                reportingAmount(each, currency, conversions.get(each.id())),
                ways.get(each.id())))
        .toList();
  }

  private static ReportingAmount reportingAmount(
      Acquisition acquisition, String currency, Conversion conversion) {
    Money total = acquisition.details().cost().total().orElse(null);
    if (total == null || currency == null) {
      return ReportingAmount.without(ReportingState.NONE, null);
    }
    if (total.currency().equals(currency)) {
      return new ReportingAmount(ReportingState.ORIGINAL, total, null, null, null, null);
    }
    if (conversion == null || !acquisition.matches(conversion)) {
      return ReportingAmount.without(ReportingState.WAITING, null);
    }
    if (!conversion.succeeded()) {
      return ReportingAmount.without(ReportingState.UNAVAILABLE, conversion.problem());
    }
    return new ReportingAmount(
        ReportingState.CONVERTED,
        conversion.result(),
        conversion.rate(),
        conversion.rateDate(),
        conversion.rateSource(),
        null);
  }

  private static AcquisitionView view(
      Acquisition acquisition,
      CymbalReference cymbal,
      ReportingAmount reporting,
      Delivery delivery) {
    AcquisitionDetails details = acquisition.details();
    return new AcquisitionView(
        acquisition.id(),
        cymbal,
        details.source(),
        details.sourceName(),
        details.acquiredOn(),
        details.cost().currency(),
        details.cost().price(),
        details.cost().shipping(),
        details.cost().feesAndTaxes(),
        details.cost().total().orElse(null),
        reporting,
        details.seller(),
        details.listingUrl(),
        details.advertisedCondition(),
        details.notes(),
        delivery == null ? null : DeliveryView.of(delivery),
        acquisition.version());
  }
}
