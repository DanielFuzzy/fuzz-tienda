package com.cymbalvault.aiingestion.application;

/**
 * What the owner decided about the QR label of a cymbal that is to be registered.
 *
 * @param payload the exact content of the code, or null to register without a label
 * @param scanned whether the owner held it in front of the camera or typed it, instead of taking it
 *     from the photos
 * @param checked whether the owner said that it belongs to this cymbal although that is not clear
 */
public record LabelChoice(String payload, boolean scanned, boolean checked) {}
