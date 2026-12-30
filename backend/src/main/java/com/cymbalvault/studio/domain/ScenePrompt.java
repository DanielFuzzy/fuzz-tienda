package com.cymbalvault.studio.domain;

/**
 * What a painter is asked for. Only rooms: a cymbal is never described, so none can be made up. The
 * answer is a background and nothing else.
 */
public final class ScenePrompt {

  /** Raise it with every change of the words. */
  public static final int VERSION = 2;

  private static final String ALWAYS =
      """
       Seen from a drummer's eyes, a little above and looking slightly down, at three quarters, \
      with a natural 50 to 70 mm lens. The camera is focused on empty air in the middle, so the \
      room behind it is softly out of focus. Portrait 4:5 composition with an unobstructed center \
      and ample negative space. One broad soft key light from the upper left, gentle fill, a \
      restrained rim light, believable falloff and shadows, neutral white balance. Practical \
      lights are dim, small and out of focus: no bare bulbs, no glare, no bloom, no HDR halos, no \
      neon spill, no orange color wash. Background plate only. Absolutely no cymbal, no circular \
      metal disc, no circular object in the center, no drum kit, no musical instrument, no stand, \
      no microphone, no mounting hardware, no people, no text, no logo, no watermark, no label, no \
      product.\
      """;

  private ScenePrompt() {}

  public static String of(ShootStyle style) {
    return switch (style) {
          case DARK_PREMIUM ->
              """
              Photorealistic empty premium recording studio, background plate: charcoal acoustic \
              panels, a little dark walnut, a worn patterned rug on a dark floor, the edge of a \
              road case in the distance, one restrained violet accent far away.\
              """;
          case VINTAGE_STUDIO ->
              """
              Photorealistic empty vintage recording studio, background plate: walnut acoustic \
              diffusers and slats, dark brown and charcoal tones, a worn patterned rug on old \
              floorboards, realistic textures without clutter.\
              """;
          case CLEAN_STUDIO ->
              """
              Photorealistic empty product photography studio, background plate: seamless \
              graphite to soft grey backdrop that bends into a matte floor, subtle natural \
              falloff, nothing else in the room.\
              """;
        }
        + ALWAYS;
  }
}
