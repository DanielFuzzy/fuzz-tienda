package com.cymbalvault.media.infrastructure;

import com.cymbalvault.media.application.PictureOptimizer;
import com.cymbalvault.media.domain.Variant;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Runs libvips as a separate program (ADR 0008), so that a picture that crashes the decoder cannot
 * take the application down. Data goes through standard streams; no name chosen by a user ever
 * reaches the command line.
 */
@Component
class VipsPictureOptimizer implements PictureOptimizer {

  private static final long MAX_PIXELS = 150_000_000;
  private static final int TIMEOUT_SECONDS = 120;
  private static final Pattern WIDTH = Pattern.compile("^width: (\\d+)$", Pattern.MULTILINE);
  private static final Pattern HEIGHT = Pattern.compile("^height: (\\d+)$", Pattern.MULTILINE);
  private static final Pattern TAKEN =
      Pattern.compile("^exif-ifd2-DateTimeOriginal: (\\d{4}:\\d{2}:\\d{2}) ", Pattern.MULTILINE);

  private final List<String> prefix;

  VipsPictureOptimizer(MediaProperties properties) {
    this.prefix = properties.imageTool();
  }

  @Override
  public LocalDate inspect(Path original) {
    String header = header(original);
    if ((long) number(WIDTH, header) * number(HEIGHT, header) > MAX_PIXELS) {
      throw new UnusablePictureException("The picture has more than 150 megapixels");
    }
    Matcher taken = TAKEN.matcher(header);
    try {
      return taken.find()
          ? LocalDate.parse(taken.group(1), DateTimeFormatter.ofPattern("uuuu:MM:dd"))
          : null;
    } catch (DateTimeParseException _) {
      return null; // Cameras without a clock write zeros.
    }
  }

  @Override
  public Rendition render(Path original, Variant variant) {
    // ">" only ever shrinks. Rotation follows EXIF by default. keep=none drops EXIF with its GPS
    // position, XMP and the colour profile, which sRGB does not need.
    byte[] webp =
        run(
            original,
            "vipsthumbnail",
            "stdin[fail_on=truncated]",
            "--size",
            variant.maxPixels() + "x" + variant.maxPixels() + ">",
            "--output-profile",
            "srgb",
            "--output",
            ".webp[Q=" + variant.quality() + ",keep=none]");
    try {
      Path result = Files.createTempFile("cymbal-vault-", ".webp");
      try {
        Files.write(result, webp);
        String header = header(result);
        return new Rendition(webp, number(WIDTH, header), number(HEIGHT, header));
      } finally {
        Files.deleteIfExists(result);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  @Override
  public byte[] losslessCopy(Path original, int maxPixels) {
    return run(
        original,
        "vipsthumbnail",
        "stdin[fail_on=truncated]",
        "--size",
        maxPixels + "x" + maxPixels + ">",
        "--output-profile",
        "srgb",
        "--output",
        ".png[compression=1,keep=none]");
  }

  @Override
  public byte[] jpegCopy(Path original, int maxPixels) {
    return run(
        original,
        "vipsthumbnail",
        "stdin[fail_on=truncated]",
        "--size",
        maxPixels + "x" + maxPixels + ">",
        "--output-profile",
        "srgb",
        "--output",
        ".jpg[Q=90,keep=none,background=255]");
  }

  private String header(Path picture) {
    return new String(run(picture, "vipsheader", "-a", "stdin"), StandardCharsets.UTF_8);
  }

  private static int number(Pattern pattern, String header) {
    Matcher matcher = pattern.matcher(header);
    if (!matcher.find()) {
      throw new IllegalStateException("libvips reported no size");
    }
    return Integer.parseInt(matcher.group(1));
  }

  private byte[] run(Path input, String... arguments) {
    List<String> command = new ArrayList<>(prefix);
    command.addAll(List.of(arguments));
    Path output = null;
    Path errors = null;
    Process process = null;
    try {
      output = Files.createTempFile("cymbal-vault-", ".out");
      errors = Files.createTempFile("cymbal-vault-", ".err");
      ProcessBuilder builder =
          new ProcessBuilder(command)
              .redirectInput(input.toFile())
              .redirectOutput(output.toFile())
              .redirectError(errors.toFile());
      // Leaves only the well-tested decoders switched on.
      builder.environment().put("VIPS_BLOCK_UNTRUSTED", "1");
      process = builder.start();
      if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        throw new IllegalStateException(arguments[0] + " took too long");
      }
      int exit = process.exitValue();
      if (exit != 0) {
        String message = Files.readString(errors);
        // libvips signs its own complaints. Anything else, such as a missing tool, a crash or a
        // stopped container, is not known to be the picture's fault and is worth another try.
        if (message.contains(arguments[0] + ": ")) {
          throw new UnusablePictureException("The picture is damaged or can't be read");
        }
        throw new IllegalStateException(arguments[0] + " ended with " + exit + ": " + message);
      }
      return Files.readAllBytes(output);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(arguments[0] + " was interrupted");
    } finally {
      if (process != null) {
        process.destroyForcibly();
      }
      delete(output);
      delete(errors);
    }
  }

  private static void delete(Path file) {
    try {
      if (file != null) {
        Files.deleteIfExists(file);
      }
    } catch (IOException _) {
      // The system clears its temporary folder.
    }
  }
}
