package com.cymbalvault.orders.application;

import com.cymbalvault.orders.domain.OrderLine;

/** The public picture of a cymbal in the shop, never a signed link to the bucket. */
public final class ShopPictures {

  private ShopPictures() {}

  /** Empty without a picture, and where others couldn't load it. */
  public static String of(String publicUrl, OrderLine line) {
    return line.photoId() == null || !publicUrl.startsWith("https://")
        ? ""
        : publicUrl
            + "/api/showroom/cymbals/"
            + line.cymbalId()
            + "/photos/"
            + line.photoId()
            + "/small";
  }
}
