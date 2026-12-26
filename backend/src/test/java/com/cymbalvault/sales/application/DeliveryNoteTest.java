package com.cymbalvault.sales.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.acquisition.api.CymbalDeliveries.Expected;
import java.time.LocalDate;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class DeliveryNoteTest {

  private static final Locale SPANISH = Locale.of("es");
  private static final LocalDate THIRD = LocalDate.of(2027, 1, 3);
  private static final Expected RANGE = new Expected(THIRD, THIRD.plusDays(4));

  @Test
  void namesTheDaysInTheLanguageOfTheOwner() {
    assertThat(DeliveryNote.renew("Ride 20\"", RANGE, SPANISH))
        .isEqualTo(
            "Aún no lo tengo: espero recibirlo entre el 3 de enero de 2027 y el 7 de enero de"
                + " 2027.\n\nRide 20\"");
    assertThat(DeliveryNote.renew(null, new Expected(null, THIRD), Locale.ENGLISH))
        .isEqualTo("Not here yet: I expect it on January 3, 2027.");
    assertThat(DeliveryNote.renew("", new Expected(null, null), Locale.ENGLISH))
        .isEqualTo("Not here yet: it is on its way to me.");
  }

  @Test
  void replacesOnlyItsOwnLine() {
    String text = DeliveryNote.renew("Mine\n\nPickup only", RANGE, SPANISH);
    String later = DeliveryNote.renew(text, new Expected(null, THIRD), Locale.ENGLISH);
    assertThat(later)
        .isEqualTo("Not here yet: I expect it on January 3, 2027.\n\nMine\n\nPickup only");
    assertThat(DeliveryNote.renew(later, null, Locale.ENGLISH)).isEqualTo("Mine\n\nPickup only");
  }

  @Test
  void noticesWhenTheTextSaysSomethingElse() {
    String text = DeliveryNote.renew("Mine", RANGE, SPANISH);
    assertThat(DeliveryNote.isCurrent(text, RANGE)).isTrue();
    assertThat(DeliveryNote.isCurrent("Mine\n" + text, RANGE)).as("moved by the owner").isTrue();
    assertThat(DeliveryNote.isCurrent(text, new Expected(null, THIRD))).isFalse();
    assertThat(DeliveryNote.isCurrent(text, null)).isFalse();
    assertThat(DeliveryNote.isCurrent("Mine", RANGE)).isFalse();
    assertThat(DeliveryNote.isCurrent(null, null)).isTrue();
  }
}
