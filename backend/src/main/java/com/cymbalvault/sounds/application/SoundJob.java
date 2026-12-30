package com.cymbalvault.sounds.application;

import com.cymbalvault.media.api.CymbalRecordings;
import com.cymbalvault.media.api.CymbalRecordings.Source;
import com.cymbalvault.shared.application.OutboxHandler;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.sounds.application.SoundTool.Decoded;
import com.cymbalvault.sounds.application.SoundTool.UnusableSoundException;
import com.cymbalvault.sounds.domain.Flag;
import com.cymbalvault.sounds.domain.Mastering;
import com.cymbalvault.sounds.domain.Mastering.Analysis;
import com.cymbalvault.sounds.domain.Mastering.Settings;
import com.cymbalvault.sounds.domain.Recording;
import com.cymbalvault.sounds.domain.RecordingRepository;
import com.cymbalvault.sounds.domain.Sound;
import com.cymbalvault.sounds.domain.Take;
import com.cymbalvault.sounds.domain.Take.Result;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Prepares the latest version of a recording and leaves it for the owner. */
@Component
class SoundJob implements OutboxHandler {

  static final String TOPIC = "sounds.prepare";

  private static final int PARTS = 160;
  private static final int SOURCE_PARTS = 400;

  /** An encoder can add a little to the peak. */
  private static final int ENCODINGS = 4;

  private final RecordingRepository recordings;
  private final CymbalRecordings files;
  private final SoundTool tool;
  private final SoundLimits limits;
  private final TransactionTemplate transaction;

  SoundJob(
      RecordingRepository recordings,
      CymbalRecordings files,
      SoundTool tool,
      SoundLimits limits,
      PlatformTransactionManager transactions) {
    this.recordings = recordings;
    this.files = files;
    this.tool = tool;
    this.limits = limits;
    this.transaction = new TransactionTemplate(transactions);
  }

  static String file(UUID takeId) {
    return takeId + ".mp3";
  }

  @Override
  public String topic() {
    return TOPIC;
  }

  @Override
  public Queue queue() {
    return Queue.HEAVY;
  }

  private record Prepared(Decoded decoded, Result result) {}

  @Override
  public void handle(UUID recordingId) {
    Optional<Recording> waiting = change(recordingId, Recording::begin);
    if (waiting.isEmpty()) {
      return;
    }
    Recording recording = waiting.get();
    try {
      Source source =
          files
              .source(recording.mediaId())
              .orElseThrow(() -> new NotFoundException("media_not_found", "File not found"));
      Prepared prepared = prepare(recording, source);
      change(recordingId, done -> done.finished(prepared.decoded().facts(), prepared.result()));
    } catch (UnusableSoundException | RuleViolationException exception) {
      change(recordingId, failed -> failed.fail(exception.getMessage()));
    } catch (NotFoundException _) {
      change(recordingId, failed -> failed.fail("The file of this recording was removed"));
    }
  }

  private Prepared prepare(Recording recording, Source source) {
    Take take = recording.latest();
    Settings settings = limits.mastering();
    Decoded decoded =
        files.withOriginal(
            source.mediaId(), file -> tool.decode(file, source.extension(), limits.mostSeconds()));
    Sound original = decoded.sound();
    Analysis found = Mastering.analyse(original, settings);
    double from = take.wantedFrom() == null ? found.from() : take.wantedFrom();
    double to =
        Math.min(original.seconds(), take.wantedTo() == null ? found.to() : take.wantedTo());
    Set<Flag> flags = EnumSet.noneOf(Flag.class);
    flags.addAll(found.flags());
    if (decoded.damaged()) {
      flags.add(Flag.DAMAGED);
    }
    if (take.wantedTo() != null) {
      flags.remove(Flag.END_UNSURE);
    }

    // What the app adds after the sound is only room, so it fades away. A cut by hand stays as
    // wanted.
    double fade = take.wantedTo() == null ? settings.tailSeconds() : 0;
    double peak = Mastering.truePeak(Mastering.render(original, from, to, 0, fade));
    double gain = Mastering.gain(peak, settings);
    if (Mastering.stillQuiet(peak, gain, settings)) {
      flags.add(Flag.QUIET);
    }
    Sound made = null;
    byte[] mp3 = null;
    double after = 0;
    for (int attempt = 0; attempt < ENCODINGS; attempt++) {
      made = Mastering.render(original, from, to, gain, fade);
      mp3 = tool.mp3(made);
      after = truePeak(mp3, made);
      if (after <= settings.ceilingDb() + 0.01) {
        break;
      }
      gain -= after - settings.ceilingDb() + 0.05;
    }
    if (after > settings.ceilingDb() + 0.01) {
      throw new IllegalStateException("The encoder kept exceeding the ceiling: " + after);
    }
    files.keepWorkFile(source.mediaId(), recording.id(), file(take.id()), mp3, "audio/mpeg");
    return new Prepared(
        decoded,
        new Result(
            from,
            to,
            gain,
            found.truePeakDb(),
            after,
            found.noiseDb(),
            flags,
            made.seconds(),
            made.rate(),
            made.channels().length,
            mp3.length,
            checksum(mp3),
            peaks(made, PARTS),
            peaks(original, SOURCE_PARTS),
            Mastering.PROCESS,
            settings.toString()));
  }

  /** What really comes out of the finished file. This also proves that it can be played. */
  private double truePeak(byte[] mp3, Sound made) {
    Sound played = tool.decode(mp3, "mp3", (int) Math.ceil(made.seconds()) + 1).sound();
    return Mastering.truePeak(played);
  }

  private static List<Integer> peaks(Sound sound, int parts) {
    return Mastering.peaks(sound, Math.min(parts, sound.length()));
  }

  private static String checksum(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  @Override
  public void giveUp(UUID recordingId) {
    change(
        recordingId,
        recording -> recording.fail("The recording could not be prepared. Try again later"));
  }

  /** Nothing happens to one that is no longer waiting. */
  private Optional<Recording> change(UUID recordingId, Consumer<Recording> outcome) {
    return transaction.execute(_ ->
        recordings
            .find(recordingId)
            .filter(Recording::busy)
            .map(recording -> {
              outcome.accept(recording);
              recordings.save(recording);
              return recording;
            }));
  }
}
