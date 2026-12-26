package com.cymbalvault.sales.application;

import com.cymbalvault.media.api.SalePhotos;
import com.cymbalvault.sales.application.MarketplaceListingProvider.Item;
import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.sales.domain.SellingSetup;
import com.cymbalvault.sales.domain.SellingSetupRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Makes the file for the publishing program, and keeps the setup for it. */
@Service
public class ExportService {

  /** Large enough for Facebook, small enough to upload quickly. */
  private static final int LARGEST_PHOTO = 2048;

  private final SalesService sales;
  private final SellingSetupRepository setups;
  private final MarketplaceListingProvider provider;
  private final SalePhotos photos;

  ExportService(
      SalesService sales,
      SellingSetupRepository setups,
      MarketplaceListingProvider provider,
      SalePhotos photos) {
    this.sales = sales;
    this.setups = setups;
    this.provider = provider;
    this.photos = photos;
  }

  /**
   * Listings count as exported once the file is complete. If it gets lost on its way to the owner,
   * it can be made again.
   */
  public MarketplaceListingProvider.Package export(List<UUID> ids) {
    SellingSetup setup = setups.current();
    setup.requireComplete();
    List<MarketplaceListing> chosen = ids.stream().distinct().map(sales::exportable).toList();
    // Loading photos takes a while, so no transaction is open meanwhile.
    MarketplaceListingProvider.Package made =
        provider.prepare(
            chosen.stream().map(each -> new Item(each.id(), each.content())).toList(),
            setup,
            id -> photos.jpeg(id, LARGEST_PHOTO));
    try {
      sales.markExported(
          chosen.stream()
              .collect(Collectors.toMap(MarketplaceListing::id, MarketplaceListing::version)));
      return made;
    } catch (RuntimeException exception) {
      try {
        Files.deleteIfExists(made.file());
      } catch (IOException suppressed) {
        exception.addSuppressed(new UncheckedIOException(suppressed));
      }
      throw exception;
    }
  }

  public SellingSetup setup() {
    return setups.current();
  }

  public void saveSetup(SellingSetup setup) {
    setups.save(setup);
  }

  /** Nothing is saved: the owner checks the suggestion first. */
  public ExportTemplate readTemplate(byte[] file) {
    return provider.readTemplate(file);
  }
}
