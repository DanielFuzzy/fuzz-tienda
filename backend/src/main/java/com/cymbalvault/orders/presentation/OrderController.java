package com.cymbalvault.orders.presentation;

import com.cymbalvault.orders.application.OrderService;
import com.cymbalvault.orders.application.OrderViews.AdminOrder;
import com.cymbalvault.orders.application.OrderViews.AdminOrders;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every order of the shop, only for admins. */
@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders")
class OrderController {

  record ShipmentRequest(
      @Size(max = 100) String carrier,
      @Size(max = 100) String tracking,
      @Size(max = 2000) String trackingUrl) {}

  private final OrderService orders;

  OrderController(OrderService orders) {
    this.orders = orders;
  }

  @GetMapping
  AdminOrders all() {
    return orders.all();
  }

  @GetMapping("/{id}")
  AdminOrder one(@PathVariable UUID id) {
    return orders.one(id);
  }

  @PostMapping("/{id}/shipment")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ship(@PathVariable UUID id, @Valid @RequestBody ShipmentRequest body) {
    orders.ship(id, body.carrier(), body.tracking(), body.trackingUrl());
  }
}
