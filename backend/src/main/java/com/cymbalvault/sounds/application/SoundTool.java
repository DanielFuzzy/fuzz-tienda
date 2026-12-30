package com.cymbalvault.sounds.application;

import com.cymbalvault.sounds.domain.Recording.Facts;
import com.cymbalvault.sounds.domain.Sound;
import java.nio.file.Path;

/** Port to whatever reads and writes sound files. It converts formats and changes nothing else. */
public interface SoundTool {

  /** Trying again would not help. The message is shown to the owner. */
  class UnusableSoundException extends RuntimeException {
    public UnusableSoundException(String message) {
      super(message);
    }
  }

  /**
   * @param damaged whether parts of the file could not be read
   */
  record Decoded(Sound sound, Facts facts, boolean damaged) {}

  /**
   * @param extension the format, as it was recognised by the content
   * @param mostSeconds longer ones are refused
   */
  Decoded decode(Path file, String extension, int mostSeconds);

  Decoded decode(byte[] file, String extension, int mostSeconds);

  /** An MP3, which every browser plays. */
  byte[] mp3(Sound sound);
}
