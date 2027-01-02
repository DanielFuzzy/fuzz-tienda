package com.cymbalvault.marketwatch.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.marketwatch.domain.Proposal.Answer;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProposalTest {

  private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");

  @Test
  void isInTheCurrencyOfTheListingAndBelowItsPrice() {
    Proposal sent = Proposal.sent(offer("75.00"), new BigDecimal("50"), NOW);
    assertThat(sent.currency()).isEqualTo("USD");
    assertThat(sent.answer()).isEqualTo(Answer.WAITING);
    for (String wrong : new String[] {"75", "80", "0", "-1", "49.999"}) {
      assertThatThrownBy(() -> Proposal.sent(offer("75.00"), new BigDecimal(wrong), NOW))
          .as(wrong)
          .isInstanceOf(RuleViolationException.class);
    }
  }

  @Test
  void isAnsweredOnce() {
    Proposal taken = Proposal.sent(offer("75.00"), BigDecimal.TEN, NOW).answered(true, NOW);
    assertThat(taken.answer()).isEqualTo(Answer.ACCEPTED);
    assertThatThrownBy(() -> taken.answered(false, NOW)).isInstanceOf(ConflictException.class);
  }

  @Test
  void countsAsContactUnlessTheFindWasBought() {
    Review fresh = Review.fresh(offer("75.00").id(), NOW);
    Review sent = fresh.propose(DecisionAction.OFFER_SENT, NOW);
    assertThat(sent.state()).isEqualTo(ReviewState.CONTACTED);
    assertThat(sent.propose(DecisionAction.OFFER_WITHDRAWN, NOW).state())
        .isEqualTo(ReviewState.SAVED);
    assertThat(
            sent.decide(DecisionAction.PURCHASE, NOW)
                .propose(DecisionAction.OFFER_ACCEPTED, NOW)
                .state())
        .isEqualTo(ReviewState.PURCHASED);
  }

  private static DiscoveredOffer offer(String price) {
    Listing listing =
        new Listing(
            "1",
            null,
            "Zildjian crash 18",
            null,
            null,
            null,
            new BigDecimal(price),
            "USD",
            null,
            null,
            Set.of(BuyingFormat.BEST_OFFER),
            "US",
            null,
            null,
            Availability.AVAILABLE);
    return DiscoveredOffer.found("stub", "US", EquipmentCategory.CYMBALS, listing, null, NOW);
  }
}
