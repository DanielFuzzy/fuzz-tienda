package com.cymbalvault.aiingestion.infrastructure;

import java.util.stream.Collectors;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;

/** What a reader would see in an email. Nothing is loaded, so the sender learns nothing. */
final class EmailText {

  private EmailText() {}

  /** Prefers the formatted version, because the plain one is often only a hint to open it. */
  static String of(String html, String plain) {
    String fromHtml = html == null || html.isBlank() ? "" : fromHtml(html);
    return fromHtml.isEmpty() ? tidy(plain == null ? "" : plain) : fromHtml;
  }

  private static String fromHtml(String html) {
    Document page = Jsoup.parse(html);
    page.select("script, style, head, title, [hidden], [style~=(?i)display:\\s*none]").remove();
    StringBuilder text = new StringBuilder();
    NodeTraversor.traverse(
        (node, _) -> {
          if (node instanceof TextNode words) {
            text.append(words.getWholeText().replaceAll("\\s+", " "));
          } else if (node instanceof Element element) {
            if (element.normalName().equals("td") || element.normalName().equals("th")) {
              text.append(' ');
            } else if (element.isBlock() || element.normalName().equals("br")) {
              text.append('\n');
            }
          }
        },
        page.body());
    return tidy(text.toString());
  }

  /** Without the long addresses of tracking links, invisible characters and empty lines. */
  private static String tidy(String text) {
    return text.replaceAll("https?://\\S{120,}", "")
        .lines()
        .map(EmailText::printable)
        .filter(line -> !line.isEmpty())
        .collect(Collectors.joining("\n"));
  }

  /** One line without invisible characters, some of which a database refuses. */
  static String printable(String line) {
    return line == null
        ? ""
        : line.replaceAll("[\\s\\u00a0]+", " ").replaceAll("[\\p{Cc}\\p{Cf}\\u034f]", "").strip();
  }
}
