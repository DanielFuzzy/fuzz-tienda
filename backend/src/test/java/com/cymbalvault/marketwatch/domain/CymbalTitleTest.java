package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CymbalTitleTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "Zildjian 20\" A Custom Ride | 20.0 | RIDE",
        "Sabian HHX 18 inch Evolution Crash | 18.0 | CRASH",
        "Meinl Byzance 22in Dual Ride | 22.0 | RIDE",
        "Paiste 2002 20-inch Crash Ride | 20.0 | CRASH_RIDE",
        "Zildjian K Custom Dark Crash 18 | 18.0 | CRASH",
        "Zildjian A 18 Medium Thin Crash | 18.0 | CRASH",
        "Paiste 2002 Crash 46 cm | 18.0 | CRASH",
        "Istanbul Agop 14'' Traditional Hi-Hats | 14.0 | HI_HAT",
        "Sabian 10\" AAX Splash | 10.0 | SPLASH",
        "Wuhan 16\" China | 16.0 | CHINA",
        "Zildjian 22\" K Ride with unlathed bell | 22.0 | RIDE",
        "Platillo Zildjian 16 pulgadas crash | 16.0 | CRASH",
      })
  void readsTheDiameterAndTheType(String title, String inches, String type) {
    CymbalTitle read = CymbalTitle.read(title);
    assertThat(read.diameterInches()).isEqualByComparingTo(inches);
    assertThat(read.type()).isEqualTo(type);
  }

  @Test
  void givesNoDiameterWhenSeveralOrNoneAreNamed() {
    assertThat(CymbalTitle.read("Zildjian 14\" hats and 18\" crash").diameterInches()).isNull();
    assertThat(CymbalTitle.read("Paiste 2002 Crash").diameterInches()).isNull();
    assertThat(CymbalTitle.read("Zildjian 2\" felts").diameterInches()).isNull();
    assertThat(CymbalTitle.read("Cymbal bag 200\"").diameterInches()).isNull();
  }

  @Test
  void aBareNumberCountsOnlyForTheSizeOfASearch() {
    assertThat(CymbalTitle.read("20", true).diameterInches()).isEqualByComparingTo("20");
    assertThat(CymbalTitle.read("Sabian 20", false).diameterInches()).isNull();
  }

  @Test
  void hiHatsArePairsUnlessOnlyATopOrABottomIsSold() {
    assertThat(CymbalTitle.read("Zildjian 14\" New Beat Hi Hats").single()).isFalse();
    assertThat(CymbalTitle.read("Zildjian 14\" New Beat Hi Hat Top").single()).isTrue();
    assertThat(CymbalTitle.read("Zildjian 14\" Hi Hat pair, top and bottom").single()).isFalse();
  }

  @Test
  void whatTheTitleLeavesOutComesFromTheSearch() {
    CymbalTitle read =
        CymbalTitle.read("Zildjian K Custom Dark").or(CymbalTitle.read("18 Crash", true));
    assertThat(read.diameterInches()).isEqualByComparingTo("18");
    assertThat(read.type()).isEqualTo("CRASH");
  }
}
