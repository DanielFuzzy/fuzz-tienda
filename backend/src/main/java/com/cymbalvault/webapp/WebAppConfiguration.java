package com.cymbalvault.webapp;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the built frontend from the address of the API, which the session cookie depends on. Only
 * the production image sets the directory. In development the Angular server does this.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("cymbal-vault.web-app.directory")
class WebAppConfiguration implements WebMvcConfigurer {

  private final Path path;
  private final Resource directory;

  WebAppConfiguration(@Value("${cymbal-vault.web-app.directory}") Path path) {
    this.path = path;
    this.directory = new FileSystemResource(path + "/");
  }

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    // The build puts a hash of the content into these names, so they can be kept forever.
    CacheControl forever = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();
    registry
        .addResourceHandler("/*.js", "/*.css")
        .addResourceLocations(directory)
        .setCacheControl(forever);
    registry
        .addResourceHandler("/media/**")
        .addResourceLocations(new FileSystemResource(path + "/media/"))
        .setCacheControl(forever);
    registry
        .addResourceHandler("/**")
        .addResourceLocations(directory)
        .setCacheControl(CacheControl.noCache())
        .resourceChain(false)
        .addResolver(new PageResolver());
  }

  /** Resource handlers never answer the bare address. */
  @Override
  public void addViewControllers(ViewControllerRegistry registry) {
    registry.addViewController("/").setViewName("forward:/index.html");
  }

  /**
   * Addresses such as /cymbals/123 are pages inside the application, which starts at index.html.
   */
  private static final class PageResolver extends PathResourceResolver {

    @Override
    protected Resource getResource(String path, Resource location) throws IOException {
      Resource file = super.getResource(path, location);
      boolean page =
          !path.startsWith("api/") && !path.startsWith("actuator/") && !path.contains(".");
      return file == null && page ? location.createRelative("index.html") : file;
    }
  }
}
