package com.cymbalvault.webapp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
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

  @BeforeEach
  void setUp() throws Exception {
    Path files = Files.createDirectory(directory.resolve("web"));
    Files.writeString(files.resolve("index.html"), "the application");
    Files.writeString(files.resolve("main-ABC.js"), "script");
    Files.writeString(
        Files.createDirectory(files.resolve("media")).resolve("font-ABC.woff2"), "font");
    Files.writeString(directory.resolve("secret"), "secret");
    AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
    context.setServletContext(new MockServletContext());
    context.register(Mvc.class, WebAppConfiguration.class);
    context
        .getEnvironment()
        .getPropertySources()
        .addFirst(
            new MockPropertySource()
                .withProperty("cymbal-vault.web-app.directory", files.toString()));
    context.refresh();
    mvc = MockMvcBuilders.webAppContextSetup(context).build();
  }

  @Test
  void bareAddressStartsTheApplication() throws Exception {
    mvc.perform(get("/")).andExpect(forwardedUrl("/index.html"));
  }

  @Test
  void everyPageStartsTheApplicationAndIsCheckedForUpdates() throws Exception {
    for (String page :
        new String[] {"/index.html", "/collection", "/cymbals/123/edit", "/q/AB-12"}) {
      mvc.perform(get(page))
          .andExpect(status().isOk())
          .andExpect(content().string("the application"))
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
