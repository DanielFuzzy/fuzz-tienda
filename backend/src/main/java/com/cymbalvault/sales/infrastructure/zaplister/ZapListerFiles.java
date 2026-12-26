package com.cymbalvault.sales.infrastructure.zaplister;

import com.cymbalvault.sales.application.MarketplaceListingProvider;
import com.cymbalvault.sales.domain.ExportField;
import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.ExportTemplate.Column;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.SaleCondition;
import com.cymbalvault.sales.domain.SellingSetup;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes a ZIP with a CSV file in ZapLister's own columns and a folder of photos for each listing.
 * The owner unpacks and imports it, because ZapLister has no interface for other programs (ADR
 * 0019).
 */
@Component
class ZapListerFiles implements MarketplaceListingProvider {

  /**
   * Names that a column may have, in lower case without spaces and signs. The template of ZapLister
   * 1.32.43 uses the English ones and calls the condition "state". The owner checks the match.
   */
  private static final Map<ExportField, Set<String>> KNOWN_NAMES =
      Map.of(
          ExportField.TITLE, Set.of("title", "titulo", "name", "nombre"),
          ExportField.PRICE, Set.of("price", "precio", "preco"),
          ExportField.CATEGORY, Set.of("category", "categoria"),
          ExportField.CONDITION, Set.of("condition", "condicion", "state", "estado", "condicao"),
          ExportField.PHOTO_FOLDER,
              Set.of(
                  "photofolder",
                  "photosfolder",
                  "photopath",
                  "photospath",
                  "folder",
                  "folderpath",
                  "imagefolder",
                  "imagesfolder",
                  "imagepath",
                  "imagespath",
                  "carpeta",
                  "carpetafotos",
                  "carpetadefotos",
                  "rutafotos"),
          ExportField.DESCRIPTION, Set.of("description", "descripcion", "descricao"),
          ExportField.LOCATION,
              Set.of("location", "ubicacion", "city", "ciudad", "localizacao", "localidade"),
          ExportField.REFERENCE, Set.of("sku"));

  /** As Facebook words them in English. ZapLister finds them in other languages by itself. */
  private static final Map<SaleCondition, String> CONDITIONS =
      Map.of(
          SaleCondition.NEW, "New",
          SaleCondition.LIKE_NEW, "Used - Like new",
          SaleCondition.GOOD, "Used - Good",
          SaleCondition.FAIR, "Used - Fair");

  /** Real times would make every file different. */
  private static final LocalDateTime SAME_TIME = LocalDateTime.of(2000, 1, 1, 0, 0);

  private final JsonMapper json;

  ZapListerFiles(JsonMapper json) {
    this.json = json;
  }

  @Override
  public ExportTemplate readTemplate(byte[] file) {
    String text = new String(file, StandardCharsets.UTF_8).replaceFirst("^\uFEFF", "");
    char separator = Csv.separatorOf(text);
    Set<ExportField> open = EnumSet.allOf(ExportField.class);
    List<Column> columns = new ArrayList<>();
    // A spreadsheet such as .xlsx starts with this too, but has no readable first line.
    List<String> names = text.indexOf('\0') >= 0 ? List.of() : Csv.firstLine(text, separator);
    if (names.stream().allMatch(String::isBlank)) {
      names = List.of();
    }
    for (String name : names) {
      String plain = plain(name);
      ExportField field =
          open.stream()
              .filter(each -> KNOWN_NAMES.get(each).contains(plain))
              .findFirst()
              .orElse(null);
      open.remove(field);
      columns.add(new Column(name.length() > 200 ? name.substring(0, 200) : name, field));
    }
    return new ExportTemplate(columns, separator);
  }

  private static String plain(String name) {
    return java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z]", "");
  }

  @Override
  public Package prepare(List<Item> items, SellingSetup setup, Photos photos) {
    String root = "cymbal-vault-" + fingerprint(items);
    char slash = setup.photoFolder().contains("\\") ? '\\' : '/';
    String folder = String.join("" + slash, setup.photoFolder(), root, "images");
    try {
      Path file = Files.createTempFile("cymbal-vault-", ".zip");
      try {
        try (OutputStream out = Files.newOutputStream(file);
            ZipOutputStream zip = new ZipOutputStream(out)) {
          put(zip, root + "/listings.csv", csv(items, setup.template(), folder, slash));
          put(zip, root + "/manifest.json", json.writeValueAsBytes(manifest(items)));
          for (Item item : items) {
            int number = 1;
            for (var photo : item.content().photos()) {
              put(
                  zip,
                  root + "/images/" + item.listingId() + "/" + photoName(number++),
                  photos.jpeg(photo));
            }
          }
        }
        return new Package(file, root + ".zip");
      } catch (IOException | RuntimeException exception) {
        Files.deleteIfExists(file);
        throw exception;
      }
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
  }

  private static byte[] csv(List<Item> items, ExportTemplate template, String folder, char slash) {
    StringBuilder text = new StringBuilder();
    Csv.line(text, template.columns().stream().map(Column::name).toList(), template.separator());
    for (Item item : items) {
      Csv.line(
          text,
          template.columns().stream()
              .map(column ->
                  column.field() == null ? "" : value(column.field(), item, folder + slash))
              .toList(),
          template.separator());
    }
    return text.toString().getBytes(StandardCharsets.UTF_8);
  }

  private static String value(ExportField field, Item item, String folder) {
    ListingContent content = item.content();
    String value =
        switch (field) {
          case TITLE -> content.title();
          case PRICE -> content.price().amount().stripTrailingZeros().toPlainString();
          case CATEGORY -> content.category();
          case CONDITION -> CONDITIONS.get(content.condition());
          case PHOTO_FOLDER -> folder + item.listingId();
          case DESCRIPTION -> content.description();
          case LOCATION -> content.location();
          case REFERENCE -> item.listingId().toString();
        };
    return value == null ? "" : value;
  }

  private static List<Map<String, Object>> manifest(List<Item> items) {
    return items.stream()
        .map(item -> {
          Map<String, Object> entry = new LinkedHashMap<>();
          entry.put("listing", item.listingId());
          entry.put("title", item.content().title());
          entry.put("price", item.content().price().amount());
          entry.put("currency", item.content().price().currency());
          entry.put("photos", item.content().photos());
          return entry;
        })
        .toList();
  }

  private static String photoName(int number) {
    return "image-%02d.jpg".formatted(number);
  }

  private static void put(ZipOutputStream zip, String name, byte[] content) throws IOException {
    ZipEntry entry = new ZipEntry(name);
    entry.setTimeLocal(SAME_TIME);
    zip.putNextEntry(entry);
    zip.write(content);
    zip.closeEntry();
  }

  /** Other listings get another folder, so that unpacking never mixes two exports. */
  private static String fingerprint(List<Item> items) {
    String everything = items.stream().map(Item::toString).collect(Collectors.joining("\n"));
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(everything.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash, 0, 4);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }
}
