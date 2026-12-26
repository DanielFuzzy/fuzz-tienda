package com.cymbalvault.sales.domain;

public interface SellingSetupRepository {

  /** Empty values until the owner has saved some. */
  SellingSetup current();

  void save(SellingSetup setup);
}
