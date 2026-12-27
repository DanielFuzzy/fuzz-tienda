package com.cymbalvault.showroom.application;

/**
 * How visitors reach the shop. Both are public anyway, and null when the owner has not set them.
 *
 * @param whatsapp the international number, only digits
 * @param messenger the name or number of the Facebook page
 */
public record ShopContact(String whatsapp, String messenger) {}
