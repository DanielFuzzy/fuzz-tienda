package com.cymbalvault.sales.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDescriptions.Damage;
import com.cymbalvault.collection.api.CymbalDescriptions.Description;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class ListingWriterTest {

  private static Description cymbal(String model, String type, String alloy, Integer grams) {
    return new Description(
        "Paiste", "2002", model, type, new BigDecimal("18.00"), alloy, grams, null, null, null);
  }

  @Test
  void writesOnlyWhatIsRecordedAndNamesTheDamage() {
    var condition =
        new Condition(
            "GOOD",
            LocalDate.of(2026, 12, 1),
            List.of(new Damage("CRACK", "2 cm at the edge"), new Damage("SCRATCH", null)));
    String text =
        new ListingWriter(Locale.ENGLISH)
            .description(cymbal("Crash", "CRASH", "CuSn8", 1390), condition);
    assertThat(text)
        .isEqualTo(
            """
            Paiste 2002 Crash 18"

            Alloy: CuSn8
            Weight: 1390 g
            Condition: Good
            Damage:
            - Crack: 2 cm at the edge
            - Scratch\
            """);
  }

  @Test
  void saysNothingAboutAConditionNobodyAssessed() {
    assertThat(
            new ListingWriter(Locale.ENGLISH)
                .description(cymbal("Crash", "CRASH", null, null), null))
        .isEqualTo("Paiste 2002 Crash 18\"");
  }

  @Test
  void writesSpanishAndAddsTheTypeWhenTheNameLacksIt() {
    ListingWriter writer = new ListingWriter(Locale.of("es"));
    assertThat(writer.title(cymbal("Medium", "RIDE", null, null)))
        .isEqualTo("Paiste 2002 Medium 18\" Ride");
    var condition = new Condition("VERY_GOOD", LocalDate.of(2026, 12, 1), List.of());
    assertThat(writer.description(cymbal("Medium", "RIDE", null, 2000), condition))
        .contains("Peso: 2000 g", "Estado: Muy bueno")
        .doesNotContain("Daños");
    assertThat(writer.title(cymbal("x".repeat(120), "RIDE", null, null))).hasSize(99);
  }
}
