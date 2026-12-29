package com.cymbalvault.media.application;

import com.cymbalvault.media.api.OrientationJudge;
import com.cymbalvault.media.domain.MediaAsset;
import com.cymbalvault.shared.application.Outbox;
import org.springframework.stereotype.Component;

/** What happens to a picture before anybody uses it. Joins the caller's transaction. */
@Component
class Preparation {

  private final Outbox outbox;
  private final OrientationJudge judge;

  Preparation(Outbox outbox, OrientationJudge judge) {
    this.outbox = outbox;
    this.judge = judge;
  }

  /**
   * Everything else is made from the prepared picture, so a photo has to be the right way up first.
   */
  void begin(MediaAsset picture) {
    outbox.add(
        picture.needsOrientation() && judge.available() ? OrientationJob.TOPIC : PictureJob.TOPIC,
        picture.id());
  }
}
