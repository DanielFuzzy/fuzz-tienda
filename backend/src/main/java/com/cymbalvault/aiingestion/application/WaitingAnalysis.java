package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.IngestionSessionRepository;
import com.cymbalvault.aiingestion.domain.SessionStatus;
import com.cymbalvault.media.api.MediaIntake;
import com.cymbalvault.media.api.MediaIntake.State;
import com.cymbalvault.shared.application.Outbox;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** An analysis that was asked for before all of its pictures were prepared. */
@Component
public class WaitingAnalysis {

  private final IngestionSessionRepository sessions;
  private final MediaIntake intake;
  private final Outbox outbox;

  WaitingAnalysis(IngestionSessionRepository sessions, MediaIntake intake, Outbox outbox) {
    this.sessions = sessions;
    this.intake = intake;
    this.outbox = outbox;
  }

  /** Joins the transaction that finishes a picture. Only the last picture starts the analysis. */
  public void pictureIsDone(UUID intakeId) {
    boolean wanted =
        sessions
            .findById(intakeId)
            .filter(session -> session.status() == SessionStatus.ANALYZING)
            .isPresent();
    if (wanted
        && intake.files(intakeId).stream().noneMatch(file -> file.state() == State.PREPARING)) {
      outbox.add(AnalysisJob.TOPIC, intakeId);
    }
  }
}
