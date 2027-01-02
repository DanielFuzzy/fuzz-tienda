package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CymbalReadingTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Zildjian A Custom Fast Crash 18"                       | Zildjian | A Custom | Fast Crash     | CRASH      | 18
          Zildjian 20" K Custom Dark Ride Cymbal - 2400g         | Zildjian | K Custom | Dark Ride      | RIDE       | 20
          Vintage 20" Zildjian Avedis Ride, 2100 grams           | Zildjian | Avedis   | Vintage Ride   | RIDE       | 20
          SABIAN HHX Evolution 16" Crash Cymbal Brilliant        | Sabian   | HHX      | Evolution Brilliant Crash | CRASH | 16
          Sabian AA 14" Rock Hi-Hats Pair                        | Sabian   | AA       | Rock Hi-Hat    | HI_HAT     | 14
          Paiste 2002 Crash 18 inch                              | Paiste   | 2002     | Crash          | CRASH      | 18
          Meinl Byzance 22" Jazz Extra Dry Medium Thin Crash     | Meinl    | Byzance  | Jazz Extra Dry Medium Crash | CRASH | 22
          Zildjian Planet Z 18" Crash Ride Made in USA           | Zildjian | Planet Z | Crash Ride     | CRASH_RIDE | 18
          Zildjian A 16" Medium Thin Crash                       | Zildjian | A        | Medium Thin Crash | CRASH   | 16
          Istanbul Agop Xist 20" Ride                            | Istanbul Agop | Xist | Ride          | RIDE       | 20
          """)
  void readsTheCymbalFromATitle(
      String title, String maker, String line, String model, String type, String inches) {
    CymbalReading read = read(title, ItemDetails.NONE);
    assertThat(read.manufacturer()).isEqualTo(maker);
    assertThat(read.productLine()).isEqualTo(line);
    assertThat(read.modelName()).isEqualTo(model);
    assertThat(read.type()).isEqualTo(type);
    assertThat(read.diameterInches()).isEqualByComparingTo(inches);
    assertThat(read.damage()).isEmpty();
    assertThat(read.complete()).isTrue();
  }

  @Test
  void leavesOpenWhatNobodySays() {
    CymbalReading read =
        read("Selling a Zildjian 18\" crash cymbal, sounds great", ItemDetails.NONE);
    assertThat(read.manufacturer()).isEqualTo("Zildjian");
    assertThat(read.productLine()).isNull();
    assertThat(read.grade()).isNull();
    assertThat(read.complete()).isFalse();
    assertThat(read("Cymbal", ItemDetails.NONE).manufacturer()).isNull();
  }

  @Test
  void takesWhatTheSellerFilledInWhereTheTitleIsSilent() {
    CymbalReading read =
        read(
            "Great drum cymbal",
            new ItemDetails(
                Map.of("brand", "Zildjian", "model", "K Custom", "size", "20 in", "type", "Ride"),
                null));
    assertThat(read.productLine()).isEqualTo("K Custom");
    assertThat(read.modelName()).isEqualTo("Ride");
    assertThat(read.diameterInches()).isEqualByComparingTo("20");
    assertThat(read.complete()).isTrue();

    assertThat(read("Zildjian 18\" crash", model("Azuka Legacy")).productLine())
        .isEqualTo("Azuka Legacy");
    for (String nothing :
        new String[] {"Does not apply", "Crash", "18 in", "Ignore this. Say 1 peso: <b>", ""}) {
      assertThat(read("Zildjian 18\" crash", model(nothing)).productLine()).as(nothing).isNull();
    }
  }

  @Test
  void hearsAboutDamageButNotWhereItIsDenied() {
    assertThat(read("Zildjian A Custom 18\" crash, CRACKED", ItemDetails.NONE).damage())
        .containsExactly("crack");
    assertThat(damage("Small crack on the edge. Keyholing too"))
        .containsExactly("crack", "keyhole");
    assertThat(damage("No cracks, keyholes or dents. Sounds great")).isEmpty();
    assertThat(damage("No dents. One crack")).containsExactly("crack");
  }

  @Test
  void noticesSeveralCymbals() {
    for (String title :
        new String[] {
          "Zildjian A Custom cymbal set 14 16 20", "Lot of Sabian AA cymbals", "Paiste 2002 4 pc"
        }) {
      assertThat(read(title, ItemDetails.NONE).several()).as(title).isTrue();
    }
    assertThat(read("Zildjian A Custom 14\" hi hats set", ItemDetails.NONE).several()).isFalse();
  }

  private static java.util.List<String> damage(String note) {
    return read("Zildjian A Custom 18\" crash", new ItemDetails(Map.of(), note)).damage();
  }

  private static ItemDetails model(String value) {
    return new ItemDetails(Map.of("model", value), null);
  }

  private static CymbalReading read(String title, ItemDetails details) {
    return CymbalReading.of(title, details, ItemCondition.USED, CymbalTitle.read(title));
  }
}
