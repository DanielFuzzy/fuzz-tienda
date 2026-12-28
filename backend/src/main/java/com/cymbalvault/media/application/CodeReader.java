package com.cymbalvault.media.application;

import java.util.List;

/** Port to the decoder of QR codes. It reads what is printed and never guesses. */
public interface CodeReader {

  /**
   * The exact texts of all codes in the picture, each one once. Codes without readable text are
   * left out.
   */
  List<String> read(byte[] png);
}
