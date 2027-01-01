package com.cymbalvault.showroom.presentation;

import com.cymbalvault.showroom.application.ShowroomService;
import com.cymbalvault.showroom.application.ShowroomViews.Selling;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Only for admins, unlike everything under {@code /api/showroom}. */
@RestController
@Tag(name = "Collection")
class SellingOverviewController {

  private final ShowroomService showroom;

  SellingOverviewController(ShowroomService showroom) {
    this.showroom = showroom;
  }

  @GetMapping("/api/selling-overview")
  List<Selling> all() {
    return showroom.selling();
  }
}
