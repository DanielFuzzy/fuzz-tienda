package com.cymbalvault.aiingestion.application;

import com.cymbalvault.acquisition.api.AcquisitionRecording.NewAcquisition;
import com.cymbalvault.acquisition.api.AcquisitionRecording.NewDelivery;
import com.cymbalvault.aiingestion.domain.IngestionSession;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.Proposal;
import com.cymbalvault.aiingestion.domain.ProposedField;
import com.cymbalvault.collection.api.CatalogEntries;
import com.cymbalvault.collection.api.CatalogEntries.ModelDescription;
import com.cymbalvault.collection.api.CymbalRegistration.Damage;
import com.cymbalvault.collection.api.CymbalRegistration.FirstAssessment;
import com.cymbalvault.collection.api.CymbalRegistration.NewCymbal;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * What the owner approved: the suggestions they saw, by their ids, and what they typed where
 * something was missing. Nothing else gets into the collection.
 *
 * @param entered replaces what was suggested for the same field
 * @param weighed whether the owner says that the weight was measured
 * @param label see {@link Sheet}
 */
public record Approval(
    Set<UUID> proposals, Map<ProposedField, String> entered, boolean weighed, LabelChoice label) {

  private static final List<ProposedField> NAMES_THE_MODEL =
      List.of(
          ProposedField.MANUFACTURER,
          ProposedField.PRODUCT_LINE,
          ProposedField.MODEL_NAME,
          ProposedField.TYPE,
          ProposedField.DIAMETER_INCHES);

  private static final List<ProposedField> DELIVERY =
      List.of(
          ProposedField.EXPECTED_FROM,
          ProposedField.EXPECTED_BY,
          ProposedField.CARRIER,
          ProposedField.TRACKING_NUMBER);

  private static final List<ProposedField> PURCHASE =
      Stream.concat(
              Stream.of(
                  ProposedField.SOURCE,
                  ProposedField.ACQUIRED_ON,
                  ProposedField.PRICE,
                  ProposedField.SHIPPING,
                  ProposedField.FEES_AND_TAXES,
                  ProposedField.SELLER,
                  ProposedField.ORDER_NUMBER,
                  ProposedField.ADVERTISED_CONDITION),
              DELIVERY.stream())
          .toList();

  /** Names the model in the catalog if it is new there. */
  Sheet toSheet(IngestionSession session, CatalogEntries catalog, LocalDate today) {
    if (!session.proposals().stream().map(Proposal::id).toList().containsAll(proposals)) {
      throw new ConflictException(
          "suggestions_changed", "The suggestions have changed. Look at them again");
    }
    List<Proposal> approved =
        session.proposals().stream().filter(each -> proposals.contains(each.id())).toList();
    Map<ProposedField, String> values = values(approved);
    List<Damage> damage =
        approved.stream()
            .filter(each -> each.field() == ProposedField.DEFECT)
            .map(each -> new Damage(each.value(), each.evidence()))
            .toList();
    if (!values.keySet().containsAll(NAMES_THE_MODEL)
        || !damage.isEmpty() && !values.containsKey(ProposedField.CONDITION_GRADE)) {
      throw new RuleViolationException("details_missing", "Fill in what is still missing");
    }
    UUID model =
        catalog.findOrCreate(
            new ModelDescription(
                values.get(ProposedField.MANUFACTURER),
                values.get(ProposedField.PRODUCT_LINE),
                values.get(ProposedField.MODEL_NAME),
                values.get(ProposedField.TYPE),
                new BigDecimal(values.get(ProposedField.DIAMETER_INCHES)),
                values.get(ProposedField.ALLOY)));
    String grade = values.get(ProposedField.CONDITION_GRADE);
    NewAcquisition purchase = purchase(values, session.language());
    return new Sheet(
        new NewCymbal(
            model,
            null,
            values.get(ProposedField.SERIAL_NUMBER),
            number(values.get(ProposedField.WEIGHT_GRAMS)),
            weightSource(values),
            number(values.get(ProposedField.PRODUCTION_YEAR)),
            values.get(ProposedField.FINISH),
            values.get(ProposedField.MARKINGS),
            values.get(ProposedField.NOTES),
            grade == null ? null : new FirstAssessment(today, grade, damage, null)),
        purchase,
        finalValues(session.proposals(), values),
        // Something that is not here yet was usually bought to be sold.
        purchase != null && purchase.delivery() != null,
        label);
  }

  /** One value for each field, except for damage, of which there can be more. */
  private Map<ProposedField, String> values(Collection<Proposal> approved) {
    Map<ProposedField, String> values = new EnumMap<>(ProposedField.class);
    for (Proposal each : approved) {
      if (each.field() != ProposedField.DEFECT && values.put(each.field(), each.value()) != null) {
        throw new RuleViolationException(
            "value_twice", "Choose one value where the suggestions disagree");
      }
    }
    entered.forEach((field, value) ->
        values.put(
            field,
            field
                .normalize(value)
                .orElseThrow(() ->
                    new RuleViolationException(
                        "value_invalid", "One of the values you typed is not possible"))));
    return values;
  }

  private String weightSource(Map<ProposedField, String> values) {
    if (!values.containsKey(ProposedField.WEIGHT_GRAMS)) {
      return null;
    }
    return weighed ? "MEASURED" : "ESTIMATED";
  }

  private static NewAcquisition purchase(
      Map<ProposedField, String> values, OwnerLanguage language) {
    if (PURCHASE.stream().noneMatch(values::containsKey)) {
      return null;
    }
    String source = values.getOrDefault(ProposedField.SOURCE, "OTHER");
    String order = values.get(ProposedField.ORDER_NUMBER);
    return new NewAcquisition(
        source,
        // Every other source needs a name of its own.
        !source.equals("OTHER") ? null : language == OwnerLanguage.SPANISH ? "Otro" : "Other",
        date(values.get(ProposedField.ACQUIRED_ON)),
        values.get(ProposedField.CURRENCY),
        amount(values.get(ProposedField.PRICE)),
        amount(values.get(ProposedField.SHIPPING)),
        amount(values.get(ProposedField.FEES_AND_TAXES)),
        values.get(ProposedField.SELLER),
        null,
        values.get(ProposedField.ADVERTISED_CONDITION),
        // A purchase has no field of its own for it.
        order == null
            ? null
            : switch (language) {
              case ENGLISH -> "Order number: " + order;
              case SPANISH -> "Número de pedido: " + order;
            },
        DELIVERY.stream().noneMatch(values::containsKey)
            ? null
            : new NewDelivery(
                values.containsKey(ProposedField.TRACKING_NUMBER),
                date(values.get(ProposedField.EXPECTED_FROM)),
                date(values.get(ProposedField.EXPECTED_BY)),
                values.get(ProposedField.CARRIER),
                values.get(ProposedField.TRACKING_NUMBER)));
  }

  /** Null for what was left out. The owner has seen all of it. */
  private Map<UUID, String> finalValues(
      List<Proposal> suggested, Map<ProposedField, String> values) {
    // Not a collector, because those reject null values.
    Map<UUID, String> result = new HashMap<>();
    for (Proposal each : suggested) {
      String value = each.field() == ProposedField.DEFECT ? each.value() : values.get(each.field());
      boolean used = proposals.contains(each.id()) || entered.containsKey(each.field());
      result.put(each.id(), used ? value : null);
    }
    return result;
  }

  private static Integer number(String value) {
    return value == null ? null : Integer.valueOf(value);
  }

  private static BigDecimal amount(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private static LocalDate date(String value) {
    return value == null ? null : LocalDate.parse(value);
  }
}
