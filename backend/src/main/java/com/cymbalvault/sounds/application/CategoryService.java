package com.cymbalvault.sounds.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import com.cymbalvault.sounds.application.SoundViews.Categories;
import com.cymbalvault.sounds.application.SoundViews.CategoryView;
import com.cymbalvault.sounds.application.SoundViews.TypeView;
import com.cymbalvault.sounds.application.SoundViews.UseView;
import com.cymbalvault.sounds.domain.Category;
import com.cymbalvault.sounds.domain.CategoryRepository;
import com.cymbalvault.sounds.domain.CategoryUse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What can be recorded, and what of it each type of cymbal needs. */
@Service
public class CategoryService {

  private final CategoryRepository categories;
  private final CymbalDirectory cymbals;

  CategoryService(CategoryRepository categories, CymbalDirectory cymbals) {
    this.categories = categories;
    this.cymbals = cymbals;
  }

  public Categories all() {
    Map<String, List<CategoryUse>> uses = categories.uses();
    return new Categories(
        categories.all().stream()
            .map(each -> new CategoryView(each.id(), each.key(), each.label(), each.builtIn()))
            .toList(),
        cymbals.types().stream()
            .sorted()
            .map(type ->
                new TypeView(
                    type,
                    uses.getOrDefault(type, List.of()).stream()
                        .map(use ->
                            new UseView(
                                use.category().id(),
                                use.required(),
                                use.active(),
                                use.x(),
                                use.y()))
                        .toList()))
            .toList());
  }

  /** Its own name is shown in every language. */
  @Transactional
  public UUID add(String label) {
    String name = Text.required(label, "Name", 80);
    if (categories.all().stream().anyMatch(each -> each.label().equalsIgnoreCase(name))) {
      throw new ConflictException("category_exists", "There already is a category with this name");
    }
    UUID id = UUID.randomUUID();
    categories.add(new Category(id, "CUSTOM_" + id, name, false));
    return id;
  }

  /** In the given order. Recordings stay, whatever is switched off or left out. */
  @Transactional
  public void assign(String type, List<UseView> wanted) {
    if (!cymbals.types().contains(type)) {
      throw new NotFoundException("cymbal_type_not_found", "This type of cymbal doesn't exist");
    }
    Map<UUID, Category> known =
        categories.all().stream().collect(Collectors.toMap(Category::id, Function.identity()));
    List<CategoryUse> uses = new ArrayList<>();
    for (UseView each : wanted) {
      Category category = known.remove(each.categoryId());
      if (category == null) {
        throw new RuleViolationException(
            "category_unknown", "Choose each category once, and only those that exist");
      }
      uses.add(
          new CategoryUse(
              category, each.required(), uses.size() + 1, each.active(), each.x(), each.y()));
    }
    categories.replaceUses(type, uses);
  }
}
