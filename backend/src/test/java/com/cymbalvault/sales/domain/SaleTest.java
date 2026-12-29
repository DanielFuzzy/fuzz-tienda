package com.cymbalvault.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.sales.domain.Sale.Costs;
import com.cymbalvault.sales.domain.Sale.Details;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SaleTest {

  private static Details sale(String price, String fees, String shipping, String other) {
    return new Details(
        LocalDate.of(2026, 12, 20),
        new Money(new BigDecimal(price), "MXN"),
        new Costs(amount(fees), amount(shipping), amount(other)),
        null);
  }

  private static BigDecimal amount(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  @Test
  void knowsWhatWasLeftAndWhetherThatIsEverything() {
    Details complete = sale("1500", "75.5", "0", "24.5");
    assertThat(complete.received()).isEqualByComparingTo("1400");
    assertThat(complete.costs().complete()).isTrue();
    Details unknown = sale("1500", null, "100", null);
    assertThat(unknown.received()).isEqualByComparingTo("1400");
    assertThat(unknown.costs().complete()).as("unknown is not zero").isFalse();
    assertThat(sale("10", "15", null, null).received()).isEqualByComparingTo("-5");
  }

  @Test
  void refusesAmountsThatCannotBe() {
    assertThatThrownBy(() -> sale("0", null, null, null))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> sale("10", "-1", null, null))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> sale("10", "0.001", null, null))
        .isInstanceOf(RuleViolationException.class);
  }
}
