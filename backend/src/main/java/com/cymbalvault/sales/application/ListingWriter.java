package com.cymbalvault.sales.application;

import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDescriptions.Damage;
import com.cymbalvault.collection.api.CymbalDescriptions.Description;
import com.cymbalvault.sales.domain.ListingContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes the first version of a listing from recorded facts alone. What is unknown is left out, and
 * recorded damage is always named.
 */
final class ListingWriter {

  private static final Map<String, String> TYPES =
      Map.of(
          "CRASH", "Crash",
          "RIDE", "Ride",
          "HI_HAT", "Hi-hat",
          "SPLASH", "Splash",
          "CHINA", "China",
          "CRASH_RIDE", "Crash/ride",
          "BELL", "Bell",
          "GONG", "Gong");

  private static final Map<String, String> ENGLISH =
      Map.ofEntries(
          Map.entry("MINT", "Mint"),
          Map.entry("EXCELLENT", "Excellent"),
          Map.entry("VERY_GOOD", "Very good"),
          Map.entry("GOOD", "Good"),
          Map.entry("FAIR", "Fair"),
          Map.entry("POOR", "Poor"),
          Map.entry("CRACK", "Crack"),
          Map.entry("KEYHOLE", "Keyhole"),
          Map.entry("EDGE_DAMAGE", "Edge damage"),
          Map.entry("DENT", "Dent"),
          Map.entry("WARP", "Warp"),
          Map.entry("SCRATCH", "Scratch"),
          Map.entry("CORROSION", "Corrosion"),
          Map.entry("LOGO_WEAR", "Logo wear"),
          Map.entry("OTHER", "Other damage"));

  private static final Map<String, String> SPANISH =
      Map.ofEntries(
          Map.entry("Alloy", "Aleación"),
          Map.entry("Weight", "Peso"),
          Map.entry("Year", "Año"),
          Map.entry("Finish", "Acabado"),
          Map.entry("Markings", "Marcas"),
          Map.entry("Condition", "Estado"),
          Map.entry("Damage", "Daños"),
          Map.entry("Cymbal", "Platillo"),
          Map.entry("Bell", "Campana"),
          Map.entry("MINT", "Como nuevo"),
          Map.entry("EXCELLENT", "Excelente"),
          Map.entry("VERY_GOOD", "Muy bueno"),
          Map.entry("GOOD", "Bueno"),
          Map.entry("FAIR", "Aceptable"),
          Map.entry("POOR", "Malo"),
          Map.entry("CRACK", "Grieta"),
          Map.entry("KEYHOLE", "Desgaste del agujero"),
          Map.entry("EDGE_DAMAGE", "Daño en el borde"),
          Map.entry("DENT", "Abolladura"),
          Map.entry("WARP", "Deformación"),
          Map.entry("SCRATCH", "Rayón"),
          Map.entry("CORROSION", "Corrosión"),
          Map.entry("LOGO_WEAR", "Logo desgastado"),
          Map.entry("OTHER", "Otro daño"));

  private final boolean spanish;

  ListingWriter(Locale language) {
    this.spanish = language.getLanguage().equals("es");
  }

  String title(Description cymbal) {
    String name =
        "%s %s %s %s\""
            .formatted(
                cymbal.manufacturer(), cymbal.productLine(), cymbal.model(), diameter(cymbal));
    String type = type(cymbal);
    String title =
        type == null || name.toLowerCase(Locale.ROOT).contains(type.toLowerCase(Locale.ROOT))
            ? name
            : name + " " + type;
    return title.length() <= ListingContent.LONGEST_TITLE
        ? title
        : title.substring(0, ListingContent.LONGEST_TITLE).strip();
  }

  /**
   * @param condition null when it was never assessed
   */
  String description(Description cymbal, Condition condition) {
    List<String> lines = new ArrayList<>();
    lines.add(title(cymbal));
    lines.add("");
    add(lines, "Alloy", cymbal.alloy());
    add(lines, "Weight", cymbal.weightGrams() == null ? null : cymbal.weightGrams() + " g");
    add(lines, "Year", cymbal.productionYear());
    add(lines, "Finish", cymbal.finish());
    add(lines, "Markings", cymbal.markings());
    if (condition != null) {
      add(lines, "Condition", word(condition.grade()));
      if (!condition.damage().isEmpty()) {
        lines.add(word("Damage") + ":");
        condition.damage().forEach(each -> lines.add("- " + damage(each)));
      }
    }
    String text = String.join("\n", lines).strip();
    return text.length() <= ListingContent.LONGEST_DESCRIPTION
        ? text
        : text.substring(0, ListingContent.LONGEST_DESCRIPTION);
  }

  private String damage(Damage damage) {
    String type = word(damage.type());
    return damage.description() == null ? type : type + ": " + damage.description();
  }

  private void add(List<String> lines, String label, Object value) {
    if (value != null) {
      lines.add(word(label) + ": " + value);
    }
  }

  private String type(Description cymbal) {
    String type = TYPES.get(cymbal.type());
    return type == null ? null : word(type);
  }

  private String word(String key) {
    String english = ENGLISH.getOrDefault(key, key);
    return spanish ? SPANISH.getOrDefault(key, english) : english;
  }

  private static String diameter(Description cymbal) {
    return cymbal.diameterInches().stripTrailingZeros().toPlainString();
  }
}
