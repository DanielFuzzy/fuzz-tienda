package com.cymbalvault.studio.domain;

/**
 * What a painter is asked for. Only rooms: a cymbal is never described, so none can be made up. The
 * answer is a background and nothing else.
 */
public final class ScenePrompt {

  /** Raise it with every change of the words. */
  public static final int VERSION = 1;

  private static final String ALWAYS =
      """
       Portrait 4:5 composition with clean edges, an unobstructed center and ample negative space. \
      The light must suit a foreground layer that is photographed separately and lit softly from \
      the upper left. Background plate only. Absolutely no cymbal, no circular metal disc, no \
      circular object in the center, no drum kit, no musical instrument, no stand, no mounting \
      hardware, no people, no text, no logo, no watermark, no label, no product.\
      """;

  private ScenePrompt() {}

  public static String of(ShootStyle style) {
    return switch (style) {
          case DARK_PREMIUM ->
              """
              Photorealistic empty premium recording-studio product-photography background plate, \
              deep charcoal and near-black acoustic panels, restrained warm tungsten practical \
              light at one side, subtle violet and purple rim ambience at the opposite side, \
              sophisticated dark floor with very soft reflections, cinematic but realistic studio \
              lighting, center kept uncluttered and dark enough for a separately composited \
              bronze-colored subject, premium boutique catalog aesthetic, realistic materials and \
              depth.\
              """;
          case VINTAGE_STUDIO ->
              """
              Photorealistic empty vintage recording-studio product-photography background plate, \
              warm walnut wood acoustic diffusion, dark brown and charcoal tones, tasteful analog \
              studio atmosphere, soft tungsten practical lights, subtle film-like warmth, \
              controlled soft shadows, clean open center with negative space for a separately \
              composited subject, refined heritage studio feeling without clutter.\
              """;
          case CLEAN_STUDIO ->
              """
              Photorealistic empty professional product-photography cyclorama background plate, \
              refined neutral graphite-to-soft-grey seamless backdrop, smooth matte floor, large \
              softbox lighting from upper left and gentle fill from right, subtle realistic ground \
              falloff, accurate neutral white balance, uncluttered open center with ample negative \
              space for a separately composited subject, premium catalog aesthetic.\
              """;
        }
        + ALWAYS;
  }
}
