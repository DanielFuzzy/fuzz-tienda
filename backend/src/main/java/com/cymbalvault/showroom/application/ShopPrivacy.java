package com.cymbalvault.showroom.application;

/**
 * Who answers for the personal data of clients, as the privacy notice has to say. All of it is
 * public. Either everything is known or nothing is, because a notice without one part is no notice.
 *
 * @param name the person or company that is responsible
 * @param address the postal address of the responsible
 * @param email where clients ask about their data
 */
public record ShopPrivacy(String name, String address, String email) {

  public static final ShopPrivacy UNKNOWN = new ShopPrivacy(null, null, null);
}
