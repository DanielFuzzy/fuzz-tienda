package com.cymbalvault.webapp;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.showroom.api.ShopItems;
import com.cymbalvault.showroom.api.ShopItems.Item;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class WebAppTest {

  @EnableWebMvc
  static class Mvc {}

  @TempDir Path directory;
  private MockMvc mvc;
  private Map<UUID, Item> shown = Map.of();

  @BeforeEach
  void setUp() throws Exception {
    Path files = Files.createDirectory(directory.resolve("web"));
    Files.writeString(
        files.resolve("index.html"), "<head><title>Shop</title></head>the application");
    Files.writeString(files.resolve("main-ABC.js"), "script");
    Files.writeString(
        Files.createDirectory(files.resolve("media")).resolve("font-ABC.woff2"), "font");
    Files.writeString(directory.resolve("secret"), "secret");
    AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
    context.setServletContext(new MockServletContext());
    context.register(Mvc.class, WebAppConfiguration.class, LinkPreviewController.class);
    ShopItems items = _ -> shown;
    context.addBeanFactoryPostProcessor(beans -> beans.registerSingleton("items", items));
    context
        .getEnvironment()
        .getPropertySources()
        .addFirst(
            new MockPropertySource()
                .withProperty("cymbal-vault.web-app.directory", files.toString())
                .withProperty("cymbal-vault.public-url", "https://shop.example"));
    context.refresh();
    mvc = MockMvcBuilders.webAppContextSetup(context).build();
  }

  @Test
  void bareAddressStartsTheApplication() throws Exception {
    mvc.perform(get("/"))
        .andExpect(status().isOk())
        .andExpect(content().string(endsWith("the application")))
        .andExpect(header().string("Cache-Control", "no-cache"));
  }

  @Test
  void linkToACymbalSaysWhichOneItIs() throws Exception {
    UUID id = UUID.randomUUID();
    UUID photo = UUID.randomUUID();
    Money price = new Money(new BigDecimal("4500.00"), "MXN");
    shown = Map.of(id, new Item(id, "K \"Dark\" <Ride> 20″", true, price, photo));
    for (String page : new String[] {"/catalogo/" + id, "/explore/" + id}) {
      mvc.perform(get(page))
          .andExpect(status().isOk())
          .andExpect(content().contentType("text/html;charset=UTF-8"))
          .andExpect(
              content()
                  .string(
                      stringContainsInOrder(
                          "<title>K &quot;Dark&quot; &lt;Ride&gt; 20″</title>",
                          "og:description\" content=\"Disponible en Fuzz Tienda por 4,500 MXN.\"",
                          "og:url\" content=\"https://shop.example/catalogo/" + id + "\"",
                          "og:image\" content=\"https://shop.example/api/showroom/cymbals/"
                              + id
                              + "/photos/"
                              + photo
                              + "\"",
                          "the application")));
    }
  }

  @Test
  void tellsNoPriceOfWhatCanNotBeBought() throws Exception {
    UUID id = UUID.randomUUID();
    Money price = new Money(new BigDecimal("4500"), "MXN");
    shown = Map.of(id, new Item(id, "Ride", false, price, null));
    mvc.perform(get("/catalogo/" + id))
        .andExpect(content().string(containsString("En la colección de Fuzz Tienda.")))
        .andExpect(content().string(containsString("https://shop.example/fuzz-tienda.png")))
        .andExpect(content().string(not(containsString("4,500"))));
  }

  @Test
  void otherPagesOfTheShopShowTheShop() throws Exception {
    for (String page :
        new String[] {"/catalogo", "/catalogo/carrito", "/catalogo/" + UUID.randomUUID()}) {
      mvc.perform(get(page))
          .andExpect(status().isOk())
          .andExpect(content().string(containsString("<title>Fuzz Tienda</title>")));
    }
  }

  @Test
  void everyPageStartsTheApplicationAndIsCheckedForUpdates() throws Exception {
    for (String page :
        new String[] {"/index.html", "/collection", "/cymbals/123/edit", "/q/AB-12"}) {
      mvc.perform(get(page))
          .andExpect(status().isOk())
          .andExpect(content().string("<head><title>Shop</title></head>the application"))
          .andExpect(header().string("Cache-Control", "no-cache"));
    }
  }

  @Test
  void hashedFilesAreKeptByTheBrowser() throws Exception {
    for (String[] file :
        new String[][] {{"/main-ABC.js", "script"}, {"/media/font-ABC.woff2", "font"}}) {
      mvc.perform(get(file[0]))
          .andExpect(content().string(file[1]))
          .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
    }
  }

  @Test
  void whatDoesNotExistIsNotDisguisedAsAPage() throws Exception {
    for (String path :
        new String[] {"/main-OLD.js", "/api/nothing", "/actuator/env", "/logo.png"}) {
      mvc.perform(get(path)).andExpect(status().isNotFound());
    }
    mvc.perform(get("/../secret")).andExpect(status().is4xxClientError());
  }
}
