package com.cymbalvault.webapp;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.showroom.api.ShopItems;
import com.cymbalvault.showroom.api.ShopItems.Item;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/**
 * Starts the application on the pages of the shop, like on any other page, but says in the HTML
 * what the page shows. WhatsApp, Facebook and others build their preview of a link from that, and
 * don't run the application. In Spanish, the language of the shop.
 */
@RestController
@ConditionalOnProperty("cymbal-vault.web-app.directory")
class LinkPreviewController {

  private static final Logger LOG = LoggerFactory.getLogger(LinkPreviewController.class);
  private static final Pattern TITLE = Pattern.compile("<title>.*?</title>", Pattern.DOTALL);
  private static final String SHOP = "Fuzz Tienda";
  private static final MediaType HTML = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

  private record Preview(String title, String description, String path, String picture) {}

  private final ShopItems items;
  private final String publicUrl;
  private final String page;

  LinkPreviewController(
      ShopItems items,
      @Value("${cymbal-vault.public-url}") String publicUrl,
      @Value("${cymbal-vault.web-app.directory}") Path directory)
      throws IOException {
    this.items = items;
    this.publicUrl = publicUrl;
    this.page = Files.readString(directory.resolve("index.html"));
  }

  @GetMapping({"/", "/catalogo", "/catalogo/", "/catalogo/platillos"})
  ResponseEntity<String> shop() {
    return answer(ofShop());
  }

  /** The second one is the address of links that were shared earlier. */
  @GetMapping({"/catalogo/{id}", "/explore/{id}"})
  ResponseEntity<String> cymbal(@PathVariable String id) {
    return answer(find(id).map(this::of).orElseGet(this::ofShop));
  }

  /** Empty for pages such as the cart, and for what is not on show. */
  private Optional<Item> find(String written) {
    try {
      UUID id = UUID.fromString(written);
      return Optional.ofNullable(items.find(List.of(id)).get(id));
    } catch (IllegalArgumentException _) {
      return Optional.empty();
    } catch (RuntimeException exception) {
      // The page itself can say what is wrong, and try again.
      LOG.warn("No preview for a link to a cymbal", exception);
      return Optional.empty();
    }
  }

  private Preview ofShop() {
    return new Preview(
        SHOP,
        "Platillos usados y de colección, con fotos reales. Encuentra el tuyo.",
        "/catalogo",
        "/fuzz-tienda.png");
  }

  private Preview of(Item item) {
    String description =
        !item.available()
            ? "En la colección de " + SHOP + "."
            : item.price() == null
                ? "Disponible en " + SHOP + ". Pregunta por el precio."
                : "Disponible en " + SHOP + " por " + written(item.price()) + ".";
    String address = "/api/showroom/cymbals/" + item.cymbalId();
    return new Preview(
        item.name(),
        description,
        "/catalogo/" + item.cymbalId(),
        item.photoId() == null ? "/fuzz-tienda.png" : address + "/photos/" + item.photoId());
  }

  private static String written(Money price) {
    NumberFormat format = NumberFormat.getInstance(Locale.of("es", "MX"));
    boolean whole = price.amount().stripTrailingZeros().scale() <= 0;
    format.setMinimumFractionDigits(whole ? 0 : 2);
    format.setMaximumFractionDigits(whole ? 0 : 2);
    return format.format(price.amount()) + " " + price.currency();
  }

  private ResponseEntity<String> answer(Preview preview) {
    String title = HtmlUtils.htmlEscape(preview.title(), "UTF-8");
    String tags =
        "<title>%s</title>\n".formatted(title)
            + meta("name", "description", preview.description())
            + meta("property", "og:type", "website")
            + meta("property", "og:site_name", SHOP)
            + meta("property", "og:locale", "es_MX")
            + meta("property", "og:title", preview.title())
            + meta("property", "og:description", preview.description())
            + meta("property", "og:url", publicUrl + preview.path())
            + meta("property", "og:image", publicUrl + preview.picture())
            + meta("name", "twitter:card", "summary_large_image");
    return ResponseEntity.ok()
        .contentType(HTML)
        .cacheControl(CacheControl.noCache())
        .body(TITLE.matcher(page).replaceFirst(Matcher.quoteReplacement(tags)));
  }

  private static String meta(String kind, String name, String content) {
    return "    <meta %s=\"%s\" content=\"%s\" />\n"
        .formatted(kind, name, HtmlUtils.htmlEscape(content, "UTF-8"));
  }
}
