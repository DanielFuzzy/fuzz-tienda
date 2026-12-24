package com.cymbalvault.collection.presentation;

import com.cymbalvault.collection.application.CatalogService;
import com.cymbalvault.collection.application.CatalogService.ManufacturerData;
import com.cymbalvault.collection.application.CatalogService.ModelData;
import com.cymbalvault.collection.application.CollectionQueries;
import com.cymbalvault.collection.application.CollectionQueries.ManufacturerView;
import com.cymbalvault.collection.application.CollectionQueries.ModelView;
import com.cymbalvault.collection.domain.CymbalType;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Catalog", description = "Manufacturers and reusable cymbal models")
class CatalogController {

  record ManufacturerRequest(
      @NotBlank @Size(max = 120) String name, @Size(max = 80) String country) {
    ManufacturerData toData() {
      return new ManufacturerData(name, country);
    }
  }

  record ModelRequest(
      @NotNull UUID manufacturerId,
      @NotBlank @Size(max = 120) String productLine,
      @NotBlank @Size(max = 120) String name,
      @NotNull CymbalType type,
      @NotNull @DecimalMin("4") @DecimalMax("80") @Digits(integer = 2, fraction = 2)
          BigDecimal diameterInches,
      @Size(max = 80) String alloy) {
    ModelData toData() {
      return new ModelData(manufacturerId, productLine, name, type, diameterInches, alloy);
    }
  }

  private final CatalogService catalog;
  private final CollectionQueries queries;

  CatalogController(CatalogService catalog, CollectionQueries queries) {
    this.catalog = catalog;
    this.queries = queries;
  }

  @GetMapping("/manufacturers")
  List<ManufacturerView> manufacturers() {
    return queries.manufacturers();
  }

  @PostMapping("/manufacturers")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse createManufacturer(@Valid @RequestBody ManufacturerRequest request) {
    return new CreatedResponse(catalog.createManufacturer(request.toData()));
  }

  @PutMapping("/manufacturers/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void updateManufacturer(@PathVariable UUID id, @Valid @RequestBody ManufacturerRequest request) {
    catalog.updateManufacturer(id, request.toData());
  }

  @DeleteMapping("/manufacturers/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void deleteManufacturer(@PathVariable UUID id) {
    catalog.deleteManufacturer(id);
  }

  @GetMapping("/cymbal-models")
  List<ModelView> models() {
    return queries.models();
  }

  @PostMapping("/cymbal-models")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse createModel(@Valid @RequestBody ModelRequest request) {
    return new CreatedResponse(catalog.createModel(request.toData()));
  }

  @PutMapping("/cymbal-models/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void updateModel(@PathVariable UUID id, @Valid @RequestBody ModelRequest request) {
    catalog.updateModel(id, request.toData());
  }

  @DeleteMapping("/cymbal-models/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void deleteModel(@PathVariable UUID id) {
    catalog.deleteModel(id);
  }
}
