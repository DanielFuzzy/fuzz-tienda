package com.cymbalvault.email.application;

/** An email as it goes out: its subject, and its body as HTML and as plain text. */
public record Rendered(String subject, String html, String text) {}
