package com.cymbalvault.acquisition.application;

import com.cymbalvault.acquisition.api.CymbalDeliveries;
import com.cymbalvault.acquisition.application.AcquisitionViews.DeliveryView;
import com.cymbalvault.acquisition.application.AcquisitionViews.OpenDelivery;
import com.cymbalvault.acquisition.domain.Acquisition;
import com.cymbalvault.acquisition.domain.AcquisitionRepository;
import com.cymbalvault.acquisition.domain.Delivery;
import com.cymbalvault.acquisition.domain.Delivery.Plan;
import com.cymbalvault.acquisition.domain.DeliveryRepository;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Follows purchases until the owner says that they are here. */
@Service
@Transactional
public class DeliveryService implements CymbalDeliveries {

  private final DeliveryRepository deliveries;
  private final AcquisitionRepository acquisitions;
  private final CymbalDirectory cymbals;
  private final Clock clock;

  DeliveryService(
      DeliveryRepository deliveries,
      AcquisitionRepository acquisitions,
      CymbalDirectory cymbals,
      Clock clock) {
    this.deliveries = deliveries;
    this.acquisitions = acquisitions;
    this.cymbals = cymbals;
    this.clock = clock;
  }

  /** Starts following a purchase, or replaces what was known about its way. */
  public void follow(UUID acquisitionId, Plan plan) {
    requireEditable(acquisitionId);
    deliveries.save(
        deliveries
            .find(acquisitionId)
            .map(known -> known.planned(plan))
            .orElseGet(() -> new Delivery(acquisitionId, plan, null)));
  }

  /** The owner's day can be one ahead of the server's. */
  public void arrived(UUID acquisitionId, LocalDate day) {
    requireEditable(acquisitionId);
    LocalDate latest = LocalDate.now(clock).plusDays(1);
    deliveries.save(load(acquisitionId).arrived(day, latest));
  }

  public void notArrived(UUID acquisitionId) {
    requireEditable(acquisitionId);
    deliveries.save(load(acquisitionId).notArrived());
  }

  /** For something that was never on its way. */
  public void unfollow(UUID acquisitionId) {
    requireEditable(acquisitionId);
    deliveries.remove(acquisitionId);
  }

  /** What is expected first comes first, unknown dates last. */
  @Transactional(readOnly = true)
  public List<OpenDelivery> open() {
    Map<UUID, Acquisition> purchases =
        acquisitions.findAll().stream()
            .collect(Collectors.toMap(Acquisition::id, Function.identity()));
    List<Delivery> open = onTheWay();
    Map<UUID, CymbalReference> names =
        cymbals.findAll(
            open.stream().map(each -> purchases.get(each.acquisitionId()).cymbalId()).toList());
    return open.stream()
        .map(each ->
            new OpenDelivery(
                each.acquisitionId(),
                names.get(purchases.get(each.acquisitionId()).cymbalId()),
                DeliveryView.of(each)))
        .filter(each -> !each.cymbal().archived())
        .sorted(
            Comparator.comparing(
                each -> each.delivery().expectedBy(),
                Comparator.nullsLast(Comparator.naturalOrder())))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, Expected> onTheirWay() {
    return open().stream()
        .collect(
            Collectors.toMap(
                each -> each.cymbal().id(),
                each -> new Expected(each.delivery().expectedFrom(), each.delivery().expectedBy()),
                (first, _) -> first));
  }

  @Override
  public void update(UUID cymbalId, News news) {
    UUID purchase =
        acquisitions.findAll().stream()
            .filter(each -> each.cymbalId().equals(cymbalId))
            .max(Comparator.comparing(Acquisition::recordedAt))
            .map(Acquisition::id)
            .orElseThrow(() ->
                new RuleViolationException(
                    "no_purchase", "This cymbal has no purchase that could be on its way"));
    requireEditable(purchase);
    Plan plan = new Plan(false, news.from(), news.by(), news.carrier(), news.trackingNumber());
    deliveries.save(
        deliveries
            .find(purchase)
            .map(known -> known.updated(plan))
            .orElseGet(() -> new Delivery(purchase, plan, null)));
  }

  private List<Delivery> onTheWay() {
    return deliveries.findAll().stream().filter(each -> each.arrivedOn() == null).toList();
  }

  private Delivery load(UUID acquisitionId) {
    return deliveries
        .find(acquisitionId)
        .orElseThrow(() ->
            new NotFoundException("delivery_not_found", "Nobody is waiting for this purchase"));
  }

  private void requireEditable(UUID acquisitionId) {
    Acquisition acquisition =
        acquisitions
            .findById(acquisitionId)
            .orElseThrow(
                () -> new NotFoundException("acquisition_not_found", "Acquisition not found"));
    if (cymbals.find(acquisition.cymbalId()).map(CymbalReference::archived).orElse(true)) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before changing its acquisition");
    }
  }
}
