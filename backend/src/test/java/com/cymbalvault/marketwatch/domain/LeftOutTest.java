package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LeftOutTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "b8 | Sabian B8 16 Crash | true",
        "b8 | Sabian B8X 16 Crash | false",
        "K | Zildjian Kick thing | false",
        "crash | Two Crashes 16 18 | true",
        "china set | Wuhan CHINA-SET 18 | true",
        "china set | Wuhan China 18 in a set | false",
        "roto | Platillo ROTO 20 | true",
        "20\" | Paiste 20\" ride | true",
        "c++ | c++ thing | true",
      })
  void findsWholeWordsInAnyCase(String word, String title, boolean found) {
    assertThat(new LeftOut(List.of(word)).in(title).isPresent()).isEqualTo(found);
  }

  @Test
  void tidiesAndKeepsWhatWasTyped() {
    LeftOut words = new LeftOut(List.of(" B8 ", "", "b8", "China   set"));
    assertThat(words.words()).containsExactly("B8", "China set");
    assertThat(LeftOut.read(words.write())).isEqualTo(words);
    assertThat(LeftOut.read("")).isEqualTo(LeftOut.NOTHING);
    assertThat(words.in(null)).isEmpty();
  }

  @Test
  void refusesWhatCanNotBeAWord() {
    List<String> many = IntStream.range(0, 31).mapToObj(i -> "w" + i).toList();
    for (List<String> wrong :
        List.of(List.of("--"), List.of("x".repeat(41)), many, Collections.singletonList("\""))) {
      assertThatThrownBy(() -> new LeftOut(wrong)).isInstanceOf(RuleViolationException.class);
    }
  }
}
