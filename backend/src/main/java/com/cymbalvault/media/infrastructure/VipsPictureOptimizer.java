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
import java.util.function.Function;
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

  private static final Pattern ORIENTATION =
      Pattern.compile("^orientation: ([1-8])$", Pattern.MULTILINE);
  private static final String LOSSLESS = ".png[compression=1,keep=none]";

  private final List<String> prefix;

  VipsPictureOptimizer(MediaProperties properties) {
    this.prefix = properties.imageTool();
  }

  @Override
  public Facts inspect(Path original) {
    String header = header(original);
    if ((long) number(WIDTH, header) * number(HEIGHT, header) > MAX_PIXELS) {
      throw new UnusablePictureException("The picture has more than 150 megapixels");
    }
    Matcher orientation = ORIENTATION.matcher(header);
    return new Facts(
        dayIn(header), orientation.find() ? Integer.valueOf(orientation.group(1)) : null);
  }

  private static LocalDate dayIn(String header) {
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
  public Rendition render(Path original, boolean turned, Variant variant) {
    byte[] webp =
        copy(original, turned, variant.maxPixels(), ".webp[Q=" + variant.quality() + ",keep=none]");
    return withFile(
        webp,
        result -> {
          String header = header(result);
          return new Rendition(webp, number(WIDTH, header), number(HEIGHT, header));
        });
  }

  @Override
  public byte[] losslessCopy(Path original, boolean turned, int maxPixels) {
    return copy(original, turned, maxPixels, LOSSLESS);
  }

  @Override
  public byte[] jpegCopy(Path original, boolean turned, int maxPixels) {
    return copy(original, turned, maxPixels, ".jpg[Q=90,keep=none,background=255]");
  }

  private byte[] copy(Path original, boolean turned, int maxPixels, String format) {
    if (!turned) {
      return upright(original, maxPixels, format);
    }
    // Half a turn only moves pixels, and nothing is compressed before the last step.
    return withFile(
        upright(original, maxPixels, LOSSLESS),
        upright -> run(upright, "vips", "rot", "stdin", format, "d180"));
  }

  /**
   * ">" only ever shrinks. Rotation follows EXIF by default. keep=none drops EXIF with its GPS
   * position, XMP and the colour profile, which sRGB does not need.
   */
  private byte[] upright(Path original, int maxPixels, String format) {
    return run(
        original,
        "vipsthumbnail",
        "stdin[fail_on=truncated]",
        "--size",
        maxPixels + "x" + maxPixels + ">",
        "--output-profile",
        "srgb",
        "--output",
        format);
  }

  private static <T> T withFile(byte[] content, Function<Path, T> use) {
    Path file = null;
    try {
      file = Files.createTempFile("cymbal-vault-", ".picture");
      Files.write(file, content);
      return use.apply(file);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    } finally {
      delete(file);
    }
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
