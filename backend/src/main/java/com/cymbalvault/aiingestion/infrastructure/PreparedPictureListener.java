package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.application.WaitingAnalysis;
import com.cymbalvault.media.api.MediaProcessingCompleted;
import com.cymbalvault.media.api.MediaProcessingFailed;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class PreparedPictureListener {

  private final WaitingAnalysis analysis;

  PreparedPictureListener(WaitingAnalysis analysis) {
    this.analysis = analysis;
  }

  @EventListener
  void on(MediaProcessingCompleted event) {
    done(event.intakeId());
  }

  /** What can't be used is left out of the analysis. */
  @EventListener
  void on(MediaProcessingFailed event) {
    done(event.intakeId());
  }

  private void done(UUID intakeId) {
    if (intakeId != null) {
      analysis.pictureIsDone(intakeId);
    }
  }
}
