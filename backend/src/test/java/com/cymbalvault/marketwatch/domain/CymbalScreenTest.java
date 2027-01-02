package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.marketwatch.domain.Screening.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CymbalScreenTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "Cymbal Arm Stand | arm",
        "Pearl Hi-Hat Stand H930 | stand",
        "Gibraltar Boom Cymbal Stand with 20 inch boom arm | boom",
        "Cymbal Bag 22 inch | bag",
        "Zildjian 20\" Cymbal Bag Black | bag",
        "Cymbal stand for 20\" ride cymbal | stand",
        "10 Cymbal Felts & Sleeves | felt",
        "Hi Hat Clutch | clutch",
        "Zildjian Cymbal Cleaner Polish | cleaner",
        "Roland CY-8 Dual Trigger Cymbal Pad | trigger",
        "Pearl Export Drum Set with Sabian Cymbals | drum set",
        "Zildjian Cymbals T-Shirt XL | shirt",
        "Hi-Hat & Cymbal Stand | stand",
        "Funda para platillos 22 | bag",
      })
  void setsAsideWhatIsSoldForCymbals(String title, String word) {
    assertThat(CymbalScreen.screen(title, null, null))
        .contains(new Screening(Reason.TITLE_WORD, word));
    assertThat(CymbalScreen.screen(title, ListedAs.CYMBALS, "cymbal"))
        .as("also when the seller chose the wrong category")
        .isPresent();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Zildjian K Custom Dark Crash 18",
        "Zildjian 20\" Ride with bag",
        "Sabian AA 18\" Crash Cymbal & Stand",
        "Paiste 2002 18\" Crash, case included",
        "Meinl Byzance 14\" Hi-Hats - no stand",
        "Sabian B8 16 crash cymbal for drum set",
        "Istanbul Agop 22\" ride in original bag",
        "Zildjian A 20 inch ride + felt",
        "Wuhan China 18 in with sleeve",
        "Zildjian Planet Z Cymbal Pack",
        "Paiste Rude Standard 18\" crash",
        "Zildjian cymbal",
      })
  void keepsCymbalsAlsoWithSomethingBesides(String title) {
    assertThat(CymbalScreen.screen(title, null, null)).isEmpty();
    assertThat(CymbalScreen.screen(title, ListedAs.CYMBALS, null)).isEmpty();
  }

  @Test
  void anotherCategoryCountsOnlyWhenTheTitleIsNoCymbalEither() {
    assertThat(CymbalScreen.screen("Cymbal spring thing", ListedAs.OTHER, null))
        .contains(new Screening(Reason.LISTED_ELSEWHERE, null));
    assertThat(CymbalScreen.screen("Zildjian 20\" Ride", ListedAs.OTHER, null)).isEmpty();
    assertThat(CymbalScreen.screen("Zildjian crash cymbal", ListedAs.OTHER, null)).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      nullValues = "-",
      value = {
        "Zildjian K Custom Dark Crash 18 | - | true",
        "Zildjian K Custom Dark Crash 18 | OTHER | true",
        "Vintage K 20 | CYMBALS | true",
        "Zildjian cymbal | - | true",
        "Cymbal spring thing | - | false",
        "Cymbal Arm Stand | CYMBALS | false",
        "20 inch kids bike, first ride | OTHER | false",
        "Ludwig 14 x 5 snare drum | - | false",
        "Shure SM57 microphone | OTHER | false",
      })
  void knowsWhatIsSurelyACymbal(String title, ListedAs listedAs, boolean cymbal) {
    assertThat(CymbalScreen.isCymbal(title, listedAs)).isEqualTo(cymbal);
  }

  @Test
  void keepsWhatTheSearchAsksFor() {
    assertThat(CymbalScreen.screen("Cymbal Bag 22 inch", null, "Zildjian cymbal bags")).isEmpty();
    assertThat(CymbalScreen.screen("Cymbal Stand", null, "cymbal -stand")).isPresent();
    assertThat(CymbalScreen.screen(null, null, null)).isEmpty();
  }
}
