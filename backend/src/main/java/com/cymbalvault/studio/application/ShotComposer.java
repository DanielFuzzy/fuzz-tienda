package com.cymbalvault.studio.application;

import com.cymbalvault.studio.domain.Shot.Made;
import com.cymbalvault.studio.domain.Sight;
import com.cymbalvault.studio.domain.Stage;
import com.cymbalvault.studio.domain.Stand;

/** Port to whatever puts a real cymbal into the room of a photoshoot. */
public interface ShotComposer {

  /**
   * @param photo a PNG
   * @param mask as large as the photo: white is cymbal, black is not
   * @param scene the empty room, in any picture format
   * @param stage where the whole cymbal goes, or null for a close-up
   * @param aroundTheBell for close-ups: whether to take the middle of a whole cymbal
   * @param plainRoom whether the room is only a backdrop
   * @param roomMayBeTurned whether left and right of the room can be swapped, so that its light
   *     comes from where it does in the photo
   * @param rimDiameter in pixels of the photo, or null for everything from side to side
   */
  record Task(
      byte[] photo,
      byte[] mask,
      byte[] scene,
      Stage stage,
      boolean aroundTheBell,
      Double rimDiameter,
      double inches,
      Stand stand,
      boolean plainRoom,
      boolean roomMayBeTurned) {}

  /** Measures how a photo was taken. Nothing is changed. */
  Sight sight(byte[] photo, byte[] mask);

  /**
   * PNG files.
   *
   * @param small the same, for lists
   * @param room the same picture without the cymbal, or null for close-ups
   * @param cymbal the cymbal alone, as large as its box, or null for close-ups
   * @param mount what lies in front of the cymbal, as large as the picture, or null without a stand
   */
  record Result(
      byte[] picture, byte[] small, byte[] room, byte[] cymbal, byte[] mount, Made facts) {}

  /**
   * Where the mask is solid, the pixels of the photo go into the picture unchanged, or evenly
   * shrunk when the photo is larger. Everything else happens around the cymbal.
   *
   * @throws PictureComposer.ComposingImpossibleException when trying again would not help
   */
  Result compose(Task task);
}
