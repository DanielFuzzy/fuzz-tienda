package com.cymbalvault.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.pricing.domain.Likeness.Known;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class LikenessTest {

  private static final Known FIND = known("Zildjian", "A Custom", "Crash", "CRASH", "18");

  @Test
  void isCloserTheMoreNamesAgree() {
    assertThat(to(known(" zildjian", "a custom", "CRASH", "CRASH", "18.0")))
        .isEqualTo(Likeness.SAME_MODEL);
    assertThat(to(known("Zildjian", "A Custom", "Fast Crash", "CRASH", "18")))
        .isEqualTo(Likeness.SAME_LINE);
    assertThat(to(known("Zildjian", "A Custom", "Crash", "CRASH", "17")))
        .isEqualTo(Likeness.SAME_LINE);
    assertThat(to(known("Zildjian", "K", "Crash", "CRASH", "18"))).isEqualTo(Likeness.SAME_MAKER);
    assertThat(to(known("Sabian", "A Custom", "Crash", "CRASH", "18")))
        .isEqualTo(Likeness.SAME_KIND);
  }

  @Test
  void isNothingForAnotherTypeOrSizeOrTheUnknown() {
    assertThat(to(known("Zildjian", "A Custom", "Crash", "RIDE", "18"))).isNull();
    assertThat(to(known("Zildjian", "A Custom", "Crash", "CRASH", "16"))).isNull();
    assertThat(to(known("Zildjian", "A Custom", "Crash", null, "18"))).isNull();
    Known nothing = new Known(null, null, null, null, null);
    assertThat(Likeness.between(nothing, nothing)).isEmpty();
    assertThat(nothing.displayName()).isNull();
    assertThat(FIND.displayName()).isEqualTo("Zildjian A Custom Crash 18″");
  }

  private static Likeness to(Known other) {
    return Likeness.between(FIND, other).orElse(null);
  }

  private static Known known(String maker, String line, String name, String type, String inches) {
    return new Known(maker, line, name, type, new BigDecimal(inches));
  }
}
