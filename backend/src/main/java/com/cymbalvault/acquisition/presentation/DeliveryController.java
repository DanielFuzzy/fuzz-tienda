package com.cymbalvault.acquisition.presentation;

import com.cymbalvault.acquisition.application.AcquisitionViews.OpenDelivery;
import com.cymbalvault.acquisition.application.DeliveryService;
import com.cymbalvault.acquisition.domain.Delivery.Plan;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Deliveries", description = "Purchases that are still on their way")
class DeliveryController {

  /** Leave out what is not known. */
  record PlanRequest(
      boolean shipped,
      LocalDate expectedFrom,
      LocalDate expectedBy,
      String carrier,
      String trackingNumber) {}

  record ArrivalRequest(@NotNull LocalDate arrivedOn) {}

  private final DeliveryService deliveries;

  DeliveryController(DeliveryService deliveries) {
    this.deliveries = deliveries;
  }

  @GetMapping("/deliveries")
  List<OpenDelivery> open() {
    return deliveries.open();
  }

  @PutMapping("/acquisitions/{id}/delivery")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void follow(@PathVariable UUID id, @Valid @RequestBody PlanRequest request) {
    deliveries.follow(
        id,
        new Plan(
            request.shipped(),
            request.expectedFrom(),
            request.expectedBy(),
            request.carrier(),
            request.trackingNumber()));
  }

  @DeleteMapping("/acquisitions/{id}/delivery")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unfollow(@PathVariable UUID id) {
    deliveries.unfollow(id);
  }

  /** Only the owner can say this. No message about a delivery does. */
  @PutMapping("/acquisitions/{id}/delivery/arrival")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void arrived(@PathVariable UUID id, @Valid @RequestBody ArrivalRequest request) {
    deliveries.arrived(id, request.arrivedOn());
  }

  @DeleteMapping("/acquisitions/{id}/delivery/arrival")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void notArrived(@PathVariable UUID id) {
    deliveries.notArrived(id);
  }
}
