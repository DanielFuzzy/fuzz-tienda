package com.cymbalvault.marketwatch.application;

import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Every provider the application knows, whether its keys are set or not. */
@Component
public class ProviderRegistry {

  private final List<DiscoveryProvider> providers;

  ProviderRegistry(List<DiscoveryProvider> providers) {
    this.providers =
        providers.stream()
            .sorted(Comparator.comparing((DiscoveryProvider p) -> p.describe().name()))
            .toList();
  }

  public List<DiscoveryProvider> all() {
    return providers;
  }

  public Optional<DiscoveryProvider> find(String key) {
    return providers.stream().filter(p -> p.describe().key().equals(key)).findFirst();
  }

  public DiscoveryProvider get(String key) {
    return find(key)
        .orElseThrow(
            () -> new NotFoundException("scout_provider_unknown", "Unknown source " + key));
  }

  /** A provider whose keys are set, or a clear refusal. */
  public DiscoveryProvider ready(String key) {
    DiscoveryProvider provider = get(key);
    if (!provider.connection().ready()) {
      throw new RuleViolationException(
          "scout_provider_not_configured",
          provider.describe().name() + " is not set up yet. Its keys are missing on the server");
    }
    return provider;
  }
}
