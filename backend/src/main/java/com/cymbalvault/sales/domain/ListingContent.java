package com.cymbalvault.sales.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** What buyers get to see. A draft may still lack everything but the title. */
public record ListingContent(
    String title,
    String description,
    Money price,
    String category,
    SaleCondition condition,
    String location,
    List<UUID> photos) {

  /** Facebook refuses longer ones. */
  public static final int LONGEST_TITLE = 99;

  public static final int LONGEST_DESCRIPTION = 5000;
  public static final int MOST_PHOTOS = 10;

  public ListingContent {
    title = Text.required(title, "Title", LONGEST_TITLE);
    description = Text.optional(description, "Description", LONGEST_DESCRIPTION);
    category = Text.optional(category, "Category", 120);
    location = Text.optional(location, "Location", 200);
    photos = List.copyOf(photos);
    if (price != null && price.amount().signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    if (photos.size() > MOST_PHOTOS) {
      throw new RuleViolationException(
          "too_many_photos", "A listing has at most " + MOST_PHOTOS + " photos");
    }
    if (new HashSet<>(photos).size() < photos.size()) {
      throw new RuleViolationException("photo_twice", "Each photo can be used once");
    }
  }

  public ListingContent withDescription(String text) {
    return new ListingContent(title, text, price, category, condition, location, photos);
  }

  ListingContent withPrice(Money asked) {
    return new ListingContent(title, description, asked, category, condition, location, photos);
  }

  void requireComplete() {
    require(price != null, "price_missing", "Enter the price you are asking");
    require(category != null, "category_missing", "Enter the category");
    require(condition != null, "condition_missing", "Choose the condition");
    require(!photos.isEmpty(), "photos_missing", "Choose at least one photo");
  }

  private static void require(boolean fulfilled, String code, String message) {
    if (!fulfilled) {
      throw new RuleViolationException(code, message);
    }
  }
}
