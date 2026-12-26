package com.cymbalvault.sales.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;

/**
 * How the owner sells. Everything may be null until it is known.
 *
 * @param marginPercent what is usually added to the purchase cost
 * @param photoFolder where exports are unpacked on the computer with the publishing program
 */
public record SellingSetup(
    String location,
    String category,
    Integer marginPercent,
    String photoFolder,
    ExportTemplate template) {

  public static final SellingSetup EMPTY = new SellingSetup(null, null, null, null, null);

  public SellingSetup {
    location = Text.optional(location, "Location", 200);
    category = Text.optional(category, "Category", 120);
    photoFolder = Text.optional(photoFolder, "Folder", 500);
    if (marginPercent != null && (marginPercent < 0 || marginPercent > 1000)) {
      throw new RuleViolationException("margin_invalid", "The margin goes from 0 to 1000 percent");
    }
    if (photoFolder != null) {
      if (!photoFolder.startsWith("/") && !photoFolder.matches("[A-Za-z]:\\\\.*|\\\\\\\\.+")) {
        throw new RuleViolationException(
            "folder_not_complete",
            "Enter the complete folder, such as /Users/ana/ZapLister or C:\\ZapLister");
      }
      photoFolder = photoFolder.replaceFirst("(?<=.)[/\\\\]+$", "");
    }
  }

  public void requireComplete() {
    if (photoFolder == null || template == null || !template.complete()) {
      throw new RuleViolationException(
          "selling_not_set_up", "Finish the setup for ZapLister on the Sales page first");
    }
  }
}
