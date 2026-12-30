package com.cymbalvault.sounds.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StrikePointTest {

  @Test
  void noPointHidesAnotherAlsoWhenAllStartInOnePlace() {
    List<CategoryUse> uses =
        List.of(use(0.78, 0.69), use(0.78, 0.69), use(0.78, 0.69), use(0.5, 0.5), use(0.5, 0.5));
    List<StrikePoint> found = new ArrayList<>(StrikePoint.of(uses, Map.of()).values());
    assertThat(found).hasSize(5);
    assertThat(found.getFirst()).isEqualTo(new StrikePoint(0.78, 0.69));
    for (int i = 0; i < found.size(); i++) {
      for (int k = 0; k < i; k++) {
        StrikePoint a = found.get(i);
        StrikePoint b = found.get(k);
        assertThat(Math.hypot(a.x() - b.x(), a.y() - b.y())).isGreaterThanOrEqualTo(0.15);
      }
    }
  }

  @Test
  void whatTheOwnerPlacedStaysAndOthersMakeRoom() {
    CategoryUse first = use(0.78, 0.69);
    CategoryUse second = use(0.2, 0.2);
    CategoryUse foot = new CategoryUse(category(), false, 3, true, null, null);
    StrikePoint own = new StrikePoint(0.77, 0.7);
    var found = StrikePoint.of(List.of(first, second, foot), Map.of(second.category().id(), own));
    assertThat(found).hasSize(2).containsEntry(second.category().id(), own);
    assertThat(found.get(first.category().id())).isNotEqualTo(new StrikePoint(0.78, 0.69));
    assertThatThrownBy(() -> new StrikePoint(1.1, 0.5)).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new StrikePoint(Double.NaN, 0.5))
        .isInstanceOf(RuleViolationException.class);
  }

  private static CategoryUse use(double x, double y) {
    return new CategoryUse(category(), true, 1, true, x, y);
  }

  private static Category category() {
    UUID id = UUID.randomUUID();
    return new Category(id, "KEY_" + id, "Name", false);
  }
}
