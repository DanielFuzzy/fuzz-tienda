package com.cymbalvault.sales.application;

import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.SellingSetup;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Port to a program that publishes listings. ZapLister only takes files that the owner imports, so
 * this makes a file. It never knows whether anything was published.
 */
public interface MarketplaceListingProvider {

  record Item(UUID listingId, ListingContent content) {}

  /** Loads a picture as a JPEG. */
  interface Photos {
    byte[] jpeg(UUID mediaId);
  }

  /** A file on this server. Whoever asked for it deletes it. */
  record Package(Path file, String name) {}

  /** Reads the program's own empty template and suggests what goes into its columns. */
  ExportTemplate readTemplate(byte[] file);

  /** The same listings and setup always give the same file. */
  Package prepare(List<Item> items, SellingSetup setup, Photos photos);
}
