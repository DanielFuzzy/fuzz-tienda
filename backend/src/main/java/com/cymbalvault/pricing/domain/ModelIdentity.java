package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.util.Locale;

/** What names a model, also one that the catalog doesn't know yet. */
public record ModelIdentity(
    String manufacturer, String productLine, String name, String type, BigDecimal diameterInches) {

  private static final BigDecimal SMALLEST = BigDecimal.valueOf(4);
  private static final BigDecimal LARGEST = BigDecimal.valueOf(80);

  public ModelIdentity {
    manufacturer = Text.required(manufacturer, "Manufacturer", 120);
    productLine = Text.required(productLine, "Product line", 120);
    name = Text.required(name, "Model name", 120);
    type = Text.required(type, "Type", 20);
    if (diameterInches == null
        || diameterInches.compareTo(SMALLEST) < 0
        || diameterInches.compareTo(LARGEST) > 0) {
      throw new RuleViolationException(
          "diameter_invalid", "The diameter must be between 4 and 80 inches");
    }
  }

  /** Equal for the same model, by the rule of the catalog, which leaves the type out. */
  public String key() {
    return String.join(
            "|",
            manufacturer,
            productLine,
            name,
            diameterInches.stripTrailingZeros().toPlainString())
        .toLowerCase(Locale.ROOT);
  }
}
