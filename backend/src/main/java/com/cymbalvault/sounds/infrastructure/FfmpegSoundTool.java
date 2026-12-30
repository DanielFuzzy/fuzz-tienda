package com.cymbalvault.sounds.infrastructure;

import com.cymbalvault.sounds.application.SoundTool;
import com.cymbalvault.sounds.domain.Recording.Facts;
import com.cymbalvault.sounds.domain.Sound;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs FFmpeg as a separate program (ADR 0052), as pictures do with libvips, so that a file that
 * crashes a decoder cannot take the application down. It only translates between files and samples.
 * Files go through standard streams, and nothing chosen by a user ever reaches the command line.
 */
@Component
class FfmpegSoundTool implements SoundTool {

  private static final int TIMEOUT_SECONDS = 120;

  /** Named, so that FFmpeg never tries a format that reads other files or addresses. */
  private static final Map<String, String> READERS =
      Map.of(
          "wav", "wav",
          "flac", "flac",
          "aiff", "aiff",
          "mp3", "mp3",
          "m4a", "mov",
          "ogg", "ogg",
          "webm", "matroska");

  /**
   * Some formats have their directory at the end, so the file must be complete before it is read.
   * Exit code 3 says that the file is to blame. A crash or a missing program is not.
   */
  private static final String WITH_FILE =
      """
      f=$(mktemp) && o=$(mktemp) || exit 1
      trap 'rm -f "$f" "$o"' EXIT
      cat > "$f" || exit 1
      command -v "$1" > /dev/null || exit 1
      %s
      code=$?
      if [ $code -gt 128 ]; then exit 1; elif [ $code -ne 0 ]; then exit 3; fi
      cat "$o"
      """;

  private static final String PROBE =
      WITH_FILE.formatted(
          """
          ffprobe -v error -protocol_whitelist file -f "$2" -select_streams a:0 -show_entries \
          stream=codec_name,sample_rate,channels,bits_per_sample,bits_per_raw_sample:format=duration \
          -of json "$f" > "$o"\
          """);

  private static final String DECODE =
      WITH_FILE.formatted(
          """
          ffmpeg -nostdin -v error -y -protocol_whitelist file -f "$2" -i "$f" -map 0:a:0 -t "$3" \
          -ac "$4" -ar "$5" -f f32le "$o" < /dev/null\
          """);

  private static final String ENCODE =
      WITH_FILE.formatted(
          """
          ffmpeg -nostdin -v error -y -protocol_whitelist file -f f32le -ac "$2" -ar "$3" -i "$f" \
          -map_metadata -1 -c:a libmp3lame -b:a 256k -f mp3 "$o" < /dev/null\
          """);

  /**
   * Said once about the empty end of every file that Chrome records, of which nothing is missing.
   * Real damage has more to say.
   */
  private static final Pattern HARMLESS =
      Pattern.compile("\\s*\\[opus @ \\w+] Error parsing Opus packet header\\.\\s*");

  private final List<String> prefix;

  FfmpegSoundTool(SoundProperties properties) {
    this.prefix = properties.tool();
  }

  @Override
  public Decoded decode(byte[] file, String extension, int mostSeconds) {
    return withFile(path -> {
      Files.write(path, file);
      return decode(path, extension, mostSeconds);
    });
  }

  @Override
  public Decoded decode(Path file, String extension, int mostSeconds) {
    String reader = READERS.get(extension);
    if (reader == null) {
      throw new UnusableSoundException("Recordings of this format can't be used");
    }
    return withFile(output -> {
      run(file, output, PROBE, "ffprobe", reader);
      JsonNode found = JsonMapper.shared().readTree(Files.readAllBytes(output));
      JsonNode stream = found.path("streams").path(0);
      int channels = stream.path("channels").asInt(0);
      int rate = stream.path("sample_rate").asInt(0);
      if (channels < 1 || rate < 1) {
        throw new UnusableSoundException("There is no sound in this file");
      }
      if (found.path("format").path("duration").asDouble(0) > mostSeconds) {
        throw tooLong();
      }
      int used = Math.min(2, channels);
      // The usual rates stay. Others become the one that MP3 and all devices know.
      int usual = rate == 44_100 ? rate : 48_000;
      String complaints =
          run(
              file,
              output,
              DECODE,
              "ffmpeg",
              reader,
              String.valueOf(mostSeconds + 1),
              String.valueOf(used),
              String.valueOf(usual));
      Sound sound = samples(output, used, usual);
      if (sound.length() < usual / 10) {
        throw new UnusableSoundException("There is no sound in this file");
      }
      if (sound.seconds() > mostSeconds) {
        throw tooLong();
      }
      Facts facts =
          new Facts(
              stream.path("codec_name").asString(null),
              rate,
              depth(stream),
              channels,
              sound.seconds());
      boolean damaged = !complaints.isBlank() && !HARMLESS.matcher(complaints).matches();
      return new Decoded(sound, facts, damaged);
    });
  }

  private static UnusableSoundException tooLong() {
    return new UnusableSoundException("The recording is longer than allowed");
  }

  /** Only formats without loss have one. The others say nothing or zero. */
  private static Integer depth(JsonNode stream) {
    int raw = stream.path("bits_per_raw_sample").asInt(0);
    int depth = raw > 0 ? raw : stream.path("bits_per_sample").asInt(0);
    return depth > 0 ? Integer.valueOf(depth) : null;
  }

  private static Sound samples(Path file, int channels, int rate) throws IOException {
    int length = (int) (Files.size(file) / 4 / channels);
    float[][] result = new float[channels][length];
    ByteBuffer buffer = ByteBuffer.allocate(4 * channels * 8192).order(ByteOrder.LITTLE_ENDIAN);
    try (FileChannel input = FileChannel.open(file)) {
      int i = 0;
      while (input.read(buffer) >= 0) {
        buffer.flip();
        while (buffer.remaining() >= 4 * channels && i < length) {
          for (int c = 0; c < channels; c++) {
            result[c][i] = buffer.getFloat();
          }
          i++;
        }
        buffer.compact();
      }
    }
    return new Sound(result, rate);
  }

  @Override
  public byte[] mp3(Sound sound) {
    int channels = sound.channels().length;
    return withFile(input -> {
      try (OutputStream output = Files.newOutputStream(input)) {
        ByteBuffer buffer = ByteBuffer.allocate(4 * channels * 8192).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < sound.length(); i++) {
          for (int c = 0; c < channels; c++) {
            buffer.putFloat(sound.channels()[c][i]);
          }
          if (!buffer.hasRemaining() || i == sound.length() - 1) {
            output.write(buffer.array(), 0, buffer.position());
            buffer.clear();
          }
        }
      }
      return withFile(output -> {
        run(
            input,
            output,
            ENCODE,
            "ffmpeg",
            String.valueOf(channels),
            String.valueOf(sound.rate()));
        return Files.readAllBytes(output);
      });
    });
  }

  /** Returns what the program complained about, although it worked. */
  private String run(Path input, Path output, String script, String... arguments) {
    List<String> command = new ArrayList<>(prefix);
    command.addAll(List.of("sh", "-c", script, "sound"));
    command.addAll(List.of(arguments));
    return withFile(errors -> {
      Process process =
          new ProcessBuilder(command)
              .redirectInput(input.toFile())
              .redirectOutput(output.toFile())
              .redirectError(errors.toFile())
              .start();
      try {
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
          throw new IllegalStateException(arguments[0] + " took too long");
        }
      } catch (InterruptedException _) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(arguments[0] + " was interrupted");
      } finally {
        process.destroyForcibly();
      }
      String message = Files.readString(errors);
      if (process.exitValue() == 3) {
        throw new UnusableSoundException("The recording is damaged or can't be read");
      }
      if (process.exitValue() != 0) {
        throw new IllegalStateException(
            arguments[0] + " ended with " + process.exitValue() + ": " + message);
      }
      return message;
    });
  }

  private interface FileUse<T> {
    T apply(Path file) throws IOException;
  }

  private static <T> T withFile(FileUse<T> use) {
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".sound");
      try {
        return use.apply(file);
      } finally {
        Files.deleteIfExists(file);
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }
}
