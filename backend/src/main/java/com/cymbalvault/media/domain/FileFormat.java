package com.cymbalvault.media.domain;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** The file formats the vault accepts, and how to recognise them by content. */
public enum FileFormat {
  JPEG("jpg", "image/jpeg"),
  PNG("png", "image/png"),
  HEIC("heic", "image/heic", "image/heif"),
  WEBP("webp", "image/webp"),
  WAV("wav", "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave"),
  FLAC("flac", "audio/flac", "audio/x-flac"),
  AIFF("aiff", "audio/aiff", "audio/x-aiff"),
  MP3("mp3", "audio/mpeg", "audio/mp3"),
  M4A("m4a", "audio/mp4", "audio/x-m4a", "audio/m4a"),
  OGG("ogg", "audio/ogg", "audio/opus"),
  /** What most browsers record. */
  WEBM("webm", "audio/webm", "video/webm"),
  PDF("pdf", "application/pdf");

  /** Enough of the start of a file for {@link #detect}. */
  public static final int SIGNATURE_BYTES = 16;

  private static final Set<String> HEIC_BRANDS =
      Set.of("heic", "heix", "heim", "heis", "mif1", "msf1");
  private static final Set<String> M4A_BRANDS =
      Set.of("M4A ", "M4B ", "mp42", "mp41", "isom", "iso2", "iso5", "iso6");

  private final String extension;
  private final String[] contentTypes;

  FileFormat(String extension, String... contentTypes) {
    this.extension = extension;
    this.contentTypes = contentTypes;
  }

  public String extension() {
    return extension;
  }

  public String contentType() {
    return contentTypes[0];
  }

  public boolean isImage() {
    return contentType().startsWith("image/");
  }

  public boolean isAudio() {
    return contentType().startsWith("audio/");
  }

  /** Finds the format a client claims. Only the content decides what the file really is. */
  public static Optional<FileFormat> claimedBy(String contentType) {
    String plain = contentType.split(";")[0].strip().toLowerCase(Locale.ROOT);
    return Arrays.stream(values())
        .filter(format -> Arrays.asList(format.contentTypes).contains(plain))
        .findFirst();
  }

  /** Recognises a file by its first bytes. */
  public static Optional<FileFormat> detect(byte[] start) {
    if (start.length < SIGNATURE_BYTES) {
      return Optional.empty();
    }
    // One character per byte, so that signatures read as they are documented.
    String head = new String(start, StandardCharsets.ISO_8859_1);
    String brand = head.substring(8, 12);
    FileFormat format = null;
    if (head.startsWith("\u00ff\u00d8\u00ff")) {
      format = JPEG;
    } else if (head.startsWith("\u0089PNG\r\n\u001a\n")) {
      format = PNG;
    } else if (head.startsWith("RIFF")) {
      format = brand.equals("WEBP") ? WEBP : brand.equals("WAVE") ? WAV : null;
    } else if (head.startsWith("ftyp", 4)) {
      format = HEIC_BRANDS.contains(brand) ? HEIC : M4A_BRANDS.contains(brand) ? M4A : null;
    } else if (head.startsWith("fLaC")) {
      format = FLAC;
    } else if (head.startsWith("FORM") && (brand.equals("AIFF") || brand.equals("AIFC"))) {
      format = AIFF;
    } else if (head.startsWith("%PDF-")) {
      format = PDF;
    } else if (head.startsWith("OggS")) {
      format = OGG;
    } else if (head.startsWith("\u001aE\u00df\u00a3")) {
      // Matroska looks the same from outside. Whoever plays it finds out.
      format = WEBM;
    } else if (head.startsWith("ID3") || isMpegAudioFrame(start)) {
      format = MP3;
    }
    return Optional.ofNullable(format);
  }

  /** Eleven sync bits, then a layer that must be III. */
  private static boolean isMpegAudioFrame(byte[] start) {
    return (start[0] & 0xff) == 0xff && (start[1] & 0xe0) == 0xe0 && (start[1] & 0x06) == 0x02;
  }
}
