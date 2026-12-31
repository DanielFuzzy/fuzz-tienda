package com.cymbalvault.orders.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cymbalvault.access.api.AccountContacts;
import com.cymbalvault.access.api.AccountContacts.Contact;
import com.cymbalvault.orders.application.PaymentGateway.Mode;
import com.cymbalvault.orders.domain.Orders;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Who can pay online with which keys. */
class CheckoutModeTest {

  private static final UUID SOMEBODY = UUID.randomUUID();

  private final OrderBook book = mock();
  private final Orders orders = mock();
  private final AccountContacts contacts = mock();
  private final PaymentGateway gateway = mock();
  private final CheckoutService checkout = new CheckoutService(book, orders, contacts, gateway);

  @ParameterizedTest
  @CsvSource({
    "OFF, false, false",
    "OFF, true, false",
    "TEST, false, false",
    "TEST, true, true",
    "LIVE_NOT_APPROVED, true, false",
    "LIVE, false, true"
  })
  void onlyAdminsTryItWithTestKeys(Mode mode, boolean admin, boolean available) {
    when(gateway.mode()).thenReturn(mode);
    when(orders.payableOf(any())).thenReturn(Optional.empty());
    when(contacts.of(SOMEBODY))
        .thenReturn(Optional.of(new Contact("a@example.com", "Ana", "es", admin)));
    assertThat(checkout.state(SOMEBODY).available()).isEqualTo(available);
  }

  @Test
  void aClientWhoAsksAnywayIsRefused() {
    when(gateway.mode()).thenReturn(Mode.TEST);
    when(contacts.of(SOMEBODY))
        .thenReturn(Optional.of(new Contact("a@example.com", "Ana", "es", false)));
    assertThatThrownBy(() -> checkout.start(SOMEBODY))
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            refused -> assertThat(refused.code()).isEqualTo("checkout_off"));
    verifyNoInteractions(book);
  }
}
