package com.cymbalvault.sounds.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One prepared version of a recording. The original stays as it is, and so does every version.
 *
 * @param wantedFrom where the owner lets it start, or null for what the app finds
 * @param wantedTo the same for the end
 * @param result null until it is ready
 */
public record Take(
    UUID id, int number, Instant createdAt, Double wantedFrom, Double wantedTo, Result result) {

  /**
   * @param from first second of the original that is in it
   * @param to the last one
   * @param gainDb by how much all of it was made louder or quieter
   * @param peakBefore true peak of the original in dBTP
   * @param peakAfter the same of the finished file, after decoding it again
   * @param noiseDb level of the quiet parts, or null when there were none
   * @param checksum SHA-256 of the file
   * @param peaks for drawing it: the loudest value of each part, from 0 to 100
   * @param sourcePeaks the same for the whole original
   * @param process version of the arithmetic
   * @param settings what it was told, for reading
   */
  public record Result(
      double from,
      double to,
      double gainDb,
      double peakBefore,
      double peakAfter,
      Double noiseDb,
      Set<Flag> flags,
      double seconds,
      int sampleRate,
      int channels,
      long bytes,
      String checksum,
      List<Integer> peaks,
      List<Integer> sourcePeaks,
      int process,
      String settings) {}

  Take finished(Result made) {
    return new Take(id, number, createdAt, wantedFrom, wantedTo, made);
  }
}
