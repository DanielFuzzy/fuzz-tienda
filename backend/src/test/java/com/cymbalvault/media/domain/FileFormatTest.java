package com.cymbalvault.media.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FileFormatTest {

  @ParameterizedTest
  @CsvSource({
    "RIFF1234WEBPVP8 , WEBP",
    "RIFF1234WAVEfmt , WAV",
    "1234ftypheic1234, HEIC",
    "1234ftypmif11234, HEIC",
    "1234ftypM4A 1234, M4A",
    "fLaC123456789012, FLAC",
    "%PDF-1.712345678, PDF",
    "FORM1234AIFF1234, AIFF",
    "OggS123456789012, OGG",
    "ID31234567890123, MP3",
    "\u00ff\u00d8\u00ff\u00e0123456789012, JPEG",
    "\u00ff\u00fb123456789012AB, MP3"
  })
  void recognisesFilesByContent(String start, FileFormat expected) {
    assertThat(detect(start)).contains(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "<svg xmlns='http://www.w3.org'>",
    "RIFF1234AVI LIST",
    "1234ftypqt  1234",
    "1234ftypavif1234",
    "MZ12345678901234",
    "ID3"
  })
  void refusesEverythingElse(String start) {
    assertThat(detect(start)).isEmpty();
  }

  @Test
  void readsClaimedTypesLeniently() {
    assertThat(FileFormat.claimedBy("Audio/X-M4A; codecs=mp4a")).contains(FileFormat.M4A);
    assertThat(FileFormat.claimedBy("image/svg+xml")).isEmpty();
    assertThat(FileFormat.claimedBy("")).isEmpty();
  }

  private static Optional<FileFormat> detect(String start) {
    return FileFormat.detect(padded(start).getBytes(StandardCharsets.ISO_8859_1));
  }

  /** CSV values lose trailing blanks, and some signatures end in one. */
  private static String padded(String start) {
    return start.length() == 15 ? start + " " : start;
  }
}
