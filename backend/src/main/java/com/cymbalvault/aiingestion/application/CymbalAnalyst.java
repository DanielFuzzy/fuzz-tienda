package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.Proposal;
import com.cymbalvault.aiingestion.domain.ProposedField;
import java.util.List;

/**
 * Port to whatever reads photos and evidence. Another provider needs another implementation of this
 * interface and nothing else.
 */
public interface CymbalAnalyst {

  /** Trying again would not help. The message is shown to the owner. */
  class AnalysisImpossibleException extends RuntimeException {
    public AnalysisImpossibleException(String message) {
      super(message);
    }
  }

  record SourceFile(String fileName, boolean evidence, String contentType, byte[] content) {}

  /**
   * What the owner said about earlier suggestions. It is right, whatever the photos seem to show.
   */
  record Correction(String note, List<Proposal> earlier) {}

  /**
   * @param text null when the owner pasted none
   * @param uploadNote what the owner said about all photos of the upload, which can show several
   *     cymbals, or null
   * @param correction null the first time
   * @param language the one to answer in
   */
  record Material(
      String text,
      String uploadNote,
      List<SourceFile> files,
      Correction correction,
      OwnerLanguage language) {}

  /**
   * An unchecked suggestion.
   *
   * @param file position in the list of files, starting at 1, or 0 for the pasted text and the
   *     notes
   */
  record Suggestion(
      ProposedField field, String value, Confidence confidence, int file, String evidence) {}

  /**
   * @param mainPhoto position of the photo that represents the cymbal best, or 0 for none
   */
  record Analysis(List<Suggestion> suggestions, int mainPhoto) {}

  /**
   * Photos that seem to show the same physical cymbal. Unchecked, too.
   *
   * @param files positions in the list of photos, starting at 1
   * @param evidence what they have in common
   */
  record SuggestedGroup(List<Integer> files, Confidence confidence, String evidence) {}

  /** False until the owner has set up an account with the provider. */
  boolean available();

  /** Shown to the owner before anything is sent. */
  String name();

  /** Any other exception means "try again later". */
  Analysis analyze(Material material);

  /**
   * Sorts photos of several cymbals. Fails in the same ways as {@link #analyze}.
   *
   * @param note what the owner said about them, or null
   */
  List<SuggestedGroup> group(List<SourceFile> photos, String note, OwnerLanguage language);
}
