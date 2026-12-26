package com.cymbalvault.sales.domain;

/** What the vault can fill into a column of a file for the publishing program. */
public enum ExportField {
  TITLE(true),
  PRICE(true),
  CATEGORY(true),
  CONDITION(true),
  PHOTO_FOLDER(true),
  DESCRIPTION(false),
  LOCATION(false),
  REFERENCE(false);

  private final boolean required;

  ExportField(boolean required) {
    this.required = required;
  }

  /** ZapLister refuses items without it. */
  public boolean required() {
    return required;
  }
}
