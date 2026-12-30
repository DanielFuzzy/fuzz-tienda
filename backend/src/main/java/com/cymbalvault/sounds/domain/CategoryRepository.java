package com.cymbalvault.sounds.domain;

import java.util.List;
import java.util.Map;

public interface CategoryRepository {

  List<Category> all();

  void add(Category category);

  /** By type of cymbal, in their order. With those that are switched off. */
  Map<String, List<CategoryUse>> uses();

  /** Replaces what belongs to this type. The categories and their recordings stay. */
  void replaceUses(String cymbalType, List<CategoryUse> uses);
}
