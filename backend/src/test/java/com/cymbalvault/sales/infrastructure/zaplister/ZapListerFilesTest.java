package com.cymbalvault.sales.infrastructure.zaplister;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.sales.application.MarketplaceListingProvider.Item;
import com.cymbalvault.sales.domain.ExportField;
import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.SaleCondition;
import com.cymbalvault.sales.domain.SellingSetup;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The column names here are made up, except where a test says otherwise. */
class ZapListerFilesTest {

  private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID PHOTO = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private final ZapListerFiles files = new ZapListerFiles(JsonMapper.builder().build());

  private ExportTemplate read(String text) {
    return files.readTemplate(text.getBytes(StandardCharsets.UTF_8));
  }

  private byte[] export(String price, SellingSetup setup) throws Exception {
    var content =
        new ListingContent(
            "Zildjian \"A\" 20\", raro",
            "Línea uno\nLínea dos",
            new Money(new BigDecimal(price), "MXN"),
            "Musical Instruments",
            SaleCondition.LIKE_NEW,
            null,
            List.of(PHOTO));
    var made = files.prepare(List.of(new Item(ID, content)), setup, id -> new byte[] {1, 2, 3});
    assertThat(made.name()).matches("cymbal-vault-[0-9a-f]{8}\\.zip");
    byte[] bytes = Files.readAllBytes(made.file());
    Files.delete(made.file());
    return bytes;
  }

  private static Map<String, String> unzip(byte[] zip) throws Exception {
    Path file = Files.createTempFile("test", ".zip");
    Files.write(file, zip);
    Map<String, String> entries = new LinkedHashMap<>();
    try (var in = new ZipInputStream(Files.newInputStream(file))) {
      for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
        entries.put(
            entry.getName().replaceFirst("^cymbal-vault-[0-9a-f]{8}/", ""),
            new String(in.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    Files.delete(file);
    return entries;
  }

  @Test
  void keepsTheColumnsOfTheTemplateAndSuggestsTheirContent() {
    ExportTemplate template =
        read("\uFEFFTítulo;Precio;\"Photo Folder\";photo_urls;sku\r\nejemplo;1;2;3;4\r\n");
    assertThat(template.separator()).isEqualTo(';');
    assertThat(template.columns())
        .containsExactly(
            new ExportTemplate.Column("Título", ExportField.TITLE),
            new ExportTemplate.Column("Precio", ExportField.PRICE),
            new ExportTemplate.Column("Photo Folder", ExportField.PHOTO_FOLDER),
            new ExportTemplate.Column("photo_urls", null),
            new ExportTemplate.Column("sku", ExportField.REFERENCE));
    assertThat(template.complete()).isFalse();
  }

  /** The first line of the template for items that ZapLister 1.32.43 saves. */
  @Test
  void understandsZapListersOwnTemplate() {
    ExportTemplate template =
        read(
            "\uFEFFtitle,price,description,imageFolder,photoUrls,category,state,location,labels,sku,"
                + "groups,hideFromFriends");
    assertThat(template.complete()).isTrue();
    assertThat(template.columns())
        .extracting(ExportTemplate.Column::field)
        .containsExactly(
            ExportField.TITLE,
            ExportField.PRICE,
            ExportField.DESCRIPTION,
            ExportField.PHOTO_FOLDER,
            null,
            ExportField.CATEGORY,
            ExportField.CONDITION,
            ExportField.LOCATION,
            null,
            ExportField.REFERENCE,
            null,
            null);
  }

  @Test
  void refusesFilesWithoutColumnNames() {
    assertThatThrownBy(() -> read("")).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> read("PK\u0003\u0004\0\0")).isInstanceOf(RuleViolationException.class);
  }

  @Test
  void fillsTheTemplateAndEscapesWhatNeedsIt() throws Exception {
    var setup =
        new SellingSetup(
            null,
            null,
            null,
            "C:\\Zap",
            read("title,price,unknown,category,condition,description,location,photo_folder,sku"));
    byte[] zip = export("1500.00", setup);
    Map<String, String> entries = unzip(zip);
    assertThat(entries)
        .containsOnlyKeys("listings.csv", "manifest.json", "images/" + ID + "/image-01.jpg");
    assertThat(entries.get("listings.csv"))
        .startsWith(
            "title,price,unknown,category,condition,description,location,photo_folder,sku\r\n"
                + "\"Zildjian \"\"A\"\" 20\"\", raro\",1500,,Musical Instruments,Used - Like new,"
                + "\"Línea uno\nLínea dos\",,C:\\Zap\\cymbal-vault-")
        .endsWith("\\images\\" + ID + "," + ID + "\r\n");
    assertThat(entries.get("manifest.json")).contains("\"MXN\"", ID.toString());
  }

  @Test
  void theSameListingsGiveTheSameFile() throws Exception {
    var setup =
        new SellingSetup(
            null, null, null, "/Users/ana", read("title,price,category,condition,photo_folder"));
    assertThat(export("99.50", setup)).isEqualTo(export("99.50", setup));
    assertThat(unzip(export("99.50", setup)).get("listings.csv")).contains(",99.5,");
    assertThat(export("99.50", setup)).isNotEqualTo(export("98", setup));
  }
}
