package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.application.CymbalAnalyst.Side;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.SourceFile;
import com.cymbalvault.aiingestion.application.CymbalAnalyst.Upright;
import com.cymbalvault.media.api.Certainty;
import com.cymbalvault.media.api.OrientationJudge;
import java.util.Arrays;
import org.springframework.stereotype.Component;

/** Has the analyst find out whether a photo is upside down. */
@Component
class AnalystOrientation implements OrientationJudge {

  private final CymbalAnalyst analyst;

  AnalystOrientation(CymbalAnalyst analyst) {
    this.analyst = analyst;
  }

  @Override
  public boolean available() {
    return analyst.available();
  }

  /** Neither picture is always the first one, so that a liking for one place can't decide. */
  @Override
  public Judgement judge(byte[] asItIs, byte[] halfTurned) {
    boolean swapped = (Arrays.hashCode(asItIs) & 1) == 1;
    Upright found =
        analyst.upright(
            picture(swapped ? halfTurned : asItIs), picture(swapped ? asItIs : halfTurned));
    Certainty certainty = Certainty.valueOf(found.confidence().name());
    // An answer that names no writing is a guess.
    if (found.picture() == Side.NEITHER || found.marking() == null || found.marking().isBlank()) {
      return new Judgement(null, certainty);
    }
    return new Judgement((found.picture() == Side.SECOND) != swapped, certainty);
  }

  private static SourceFile picture(byte[] jpeg) {
    return new SourceFile("photo.jpg", false, "image/jpeg", jpeg);
  }
}
