package com.cymbalvault.marketwatch.presentation;

import static com.cymbalvault.CsrfCookie.csrfCookie;
import static com.cymbalvault.ScoutProviderStub.listing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cymbalvault.IntegrationTest;
import com.cymbalvault.ScoutProviderStub;
import com.cymbalvault.marketwatch.api.OpportunityPurchased;
import com.cymbalvault.marketwatch.application.ProviderException;
import com.cymbalvault.marketwatch.application.ProviderException.Kind;
import com.cymbalvault.marketwatch.application.ScoutScheduler;
import com.cymbalvault.marketwatch.application.Screenings;
import com.cymbalvault.marketwatch.domain.EstafetaRates;
import com.cymbalvault.marketwatch.domain.ItemDetails;
import com.cymbalvault.marketwatch.domain.OfferRepository;
import com.cymbalvault.shared.infrastructure.OutboxWorker;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Gear Scout from the owner's side: searches, their schedule, the runs and the finds. */
@IntegrationTest
@WithMockUser(roles = "ADMIN")
class ScoutApiIT {

  private static final String API = "/api/marketwatch";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ScoutProviderStub market;
  @Autowired ScoutScheduler scheduler;
  @Autowired Screenings screenings;
  @Autowired OutboxWorker worker;
  @Autowired OfferRepository repository;
  @Autowired ApplicationEvents events;

  @BeforeEach
  void empty() {
    jdbc.execute(
        "truncate marketwatch.search_definition, marketwatch.offer, marketwatch.usage cascade");
    jdbc.update("delete from messaging.outbox where topic like 'marketwatch.%'");
    market.reset();
  }

  @Test
  void findsOffersOnScheduleWithoutDoublingThem() throws Exception {
    market.pages.add(List.of(listing("a1", "180.00"), listing("a2", "199.00")));
    String search =
        create(
            "{'provider':'stub','marketplace':'STUB_US','settings':{'color':'red'},"
                + "'schedule':{'kind':'EVERY_HOURS','hours':2,'zone':'America/Mazatlan'}}");

    owner(get(API + "/search-definitions/" + search))
        .andExpect(jsonPath("$.criteria.category").value("CYMBALS"))
        .andExpect(jsonPath("$.subscriptions[0].settings.color").value("red"))
        .andExpect(jsonPath("$.subscriptions[0].providerReady").value(true))
        .andExpect(jsonPath("$.subscriptions[0].support[1].support").value("APPROXIMATED"))
        .andExpect(jsonPath("$.subscriptions[0].support[2].support").value("UNSUPPORTED"));

    assertThat(scheduler.queueDue()).isEqualTo(1);
    assertThat(scheduler.queueDue()).as("the next run is two hours away").isZero();
    worker.drain();

    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].status").value("SUCCEEDED"))
        .andExpect(jsonPath("$.items[0].trigger").value("SCHEDULED"))
        .andExpect(jsonPath("$.items[0].definitionName").value("Dark crash"))
        .andExpect(jsonPath("$.items[0].found").value(2))
        .andExpect(jsonPath("$.items[0].newOffers").value(2))
        .andExpect(jsonPath("$.items[0].calls").value(1))
        .andExpect(jsonPath("$.items[0].criteriaNotes.length()").value(2));
    owner(get(API + "/opportunities"))
        .andExpect(jsonPath("$.total").value(2))
        .andExpect(jsonPath("$.items[0].state").value("NEW"))
        .andExpect(jsonPath("$.items[0].attribution").value("Stub market"))
        .andExpect(jsonPath("$.items[0].hidden").value(false))
        .andExpect(jsonPath("$.items[0].price.amount").isNumber());

    market.pages.set(0, List.of(listing("a1", "170.00"), listing("a2", "199.00")));
    makeSubscriptionsDue();
    assertThat(scheduler.queueDue()).isEqualTo(1);
    worker.drain();

    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.items[0].newOffers").value(0))
        .andExpect(jsonPath("$.items[0].updatedOffers").value(1));
    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(2));
    String a1 = offerId("a1");
    owner(get(API + "/opportunities/" + a1))
        .andExpect(jsonPath("$.snapshots.length()").value(2))
        .andExpect(jsonPath("$.snapshots[0].price.amount").value(170.0))
        .andExpect(jsonPath("$.sightings[0].definitionName").value("Dark crash"));
    owner(get(API + "/search-definitions/" + search))
        .andExpect(jsonPath("$.newOffers").value(2))
        .andExpect(jsonPath("$.subscriptions[0].lastOutcome").value("SUCCEEDED"));
  }

  @Test
  void leavesOutWhatBreaksTheCriteriaOrComesTwice() throws Exception {
    market.pages.add(List.of(listing("b1", "150.00"), listing("b2", "900.00")));
    market.pages.add(List.of(listing("b1", "150.00"), listing("b3", "100.00")));
    String subscription = subscriptionOf(create(stub()));

    run(subscription).andExpect(status().isAccepted());
    worker.drain();

    owner(get(API + "/executions?subscription=" + subscription))
        .andExpect(jsonPath("$.items[0].pages").value(2))
        .andExpect(jsonPath("$.items[0].found").value(4))
        .andExpect(jsonPath("$.items[0].rejected").value(1))
        .andExpect(jsonPath("$.items[0].duplicates").value(1))
        .andExpect(jsonPath("$.items[0].newOffers").value(2))
        .andExpect(jsonPath("$.items[0].trigger").value("MANUAL"));
  }

  @Test
  void keepsTheOwnersDecisionsWhateverTheSearchFindsAgain() throws Exception {
    market.pages.add(List.of(listing("c1", "180.00")));
    String subscription = subscriptionOf(create(stub()));
    run(subscription);
    worker.drain();
    String offer = offerId("c1");

    decide(offer, 0, "DISMISS", "Too far away").andExpect(status().isNoContent());
    decide(offer, 0, "SAVE", null).andExpect(status().isConflict());
    run(subscription);
    worker.drain();
    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.state").value("DISMISSED"));
    owner(get(API + "/opportunities?shelf=NEW")).andExpect(jsonPath("$.total").value(0));

    decide(offer, 1, "RESTORE", null).andExpect(status().isNoContent());
    send(put(API + "/opportunities/" + offer + "/note"), "{'version':2,'note':'Ask for photos'}")
        .andExpect(status().isNoContent());
    Integer before = cymbals();
    decide(offer, 3, "PURCHASE", null).andExpect(status().isNoContent());

    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.state").value("PURCHASED"))
        .andExpect(jsonPath("$.offer.note").value("Ask for photos"))
        .andExpect(jsonPath("$.decisions.length()").value(3))
        .andExpect(jsonPath("$.decisions[2].reason").value("Too far away"));
    assertThat(events.stream(OpportunityPurchased.class))
        .anySatisfy(event -> assertThat(event.category()).isEqualTo("CYMBALS"));
    assertThat(events.stream(OpportunityPurchased.class)).hasSize(1);
    assertThat(cymbals()).as("nothing is registered").isEqualTo(before);
  }

  @Test
  void setsAsideWhatIsNoCymbalUntilTheOwnerSaysOtherwise() throws Exception {
    market.pages.add(
        List.of(
            listing("n1", "180.00"),
            listing("n2", "150.00", "Gibraltar Cymbal Arm Stand"),
            listing("n3", "150.00", "Cymbal Bag 22 inch")));
    String search = create(stub());
    String subscription = subscriptionOf(search);
    run(subscription);
    worker.drain();
    String stand = offerId("n2");

    owner(get(API + "/opportunities"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].setAside").doesNotExist());
    owner(get(API + "/opportunities?shelf=SET_ASIDE")).andExpect(jsonPath("$.total").value(2));
    owner(get(API + "/opportunities?shelf=ALL")).andExpect(jsonPath("$.total").value(3));
    owner(get(API + "/overview")).andExpect(jsonPath("$.offers.NEW").value(1));
    owner(get(API + "/search-definitions/" + search)).andExpect(jsonPath("$.newOffers").value(1));
    owner(get(API + "/opportunities/" + stand))
        .andExpect(jsonPath("$.offer.setAside.reason").value("TITLE_WORD"))
        .andExpect(jsonPath("$.offer.setAside.word").value("arm"));

    send(post(API + "/opportunities/" + stand + "/cymbal"), "{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setAside").doesNotExist());
    run(subscription);
    worker.drain();
    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(2));

    judge(offerId("n3"), "{'version':0,'good':true}")
        .andExpect(jsonPath("$.state").value("SAVED"))
        .andExpect(jsonPath("$.setAside").doesNotExist());
    owner(get(API + "/opportunities?shelf=SET_ASIDE")).andExpect(jsonPath("$.total").value(0));
  }

  @Test
  void showsOnlyWhatIsSurelyACymbal() throws Exception {
    market.pages.add(
        List.of(
            listing("p1", "180.00"),
            listing("p2", "150.00", "Cymbal spring thing"),
            listing("p3", "150.00", "Cymbal Stand")));
    run(subscriptionOf(create(stub())));
    worker.drain();

    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(2));
    owner(get(API + "/opportunities?cymbals=true"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].id").value(offerId("p1")));
    send(post(API + "/opportunities/" + offerId("p3") + "/cymbal"), "{}");
    owner(get(API + "/opportunities?cymbals=true&shelf=ALL"))
        .andExpect(jsonPath("$.total").value(2));
  }

  @Test
  void leavesOutTheWordsOfTheOwner() throws Exception {
    String search = create(stub());
    market.pages.add(
        List.of(listing("o1", "180.00"), listing("o2", "150.00", "Zildjian ZBT 18 Crash cymbal")));
    run(subscriptionOf(search));
    worker.drain();
    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(2));

    String path = API + "/search-definitions/" + search;
    int version = JsonPath.read(body(owner(get(path))), "$.version");
    String edited =
        "{'version':"
            + version
            + ",'search':{'name':'Dark crash','priority':'HIGH','criteria':{'category':'CYMBALS',"
            + "'brand':'Zildjian','leftOut':['zbt']}}}";
    send(put(path), edited).andExpect(status().is2xxSuccessful());

    owner(get(path)).andExpect(jsonPath("$.criteria.leftOut[0]").value("zbt"));
    owner(get(API + "/opportunities"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].id").value(offerId("o1")));
    owner(get(API + "/opportunities?shelf=SET_ASIDE"))
        .andExpect(jsonPath("$.items[0].setAside.reason").value("OWN_WORD"))
        .andExpect(jsonPath("$.items[0].setAside.word").value("zbt"));
  }

  @Test
  void looksAtFindsFromBeforeTheRules() throws Exception {
    market.pages.add(
        List.of(
            listing("o1", "150.00", "Cymbal Felts 10 pack"),
            listing("o2", "150.00", "Hi-Hat Stand")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    decide(offerId("o2"), 0, "SAVE", null);
    jdbc.update("delete from marketwatch.screening");
    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(1));

    assertThat(screenings.screenOld()).isEqualTo(2);
    assertThat(screenings.screenOld()).isZero();
    owner(get(API + "/opportunities")).andExpect(jsonPath("$.total").value(0));
    owner(get(API + "/opportunities?shelf=SAVED"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].setAside").doesNotExist());
  }

  @Test
  void keepsTheOwnersVerdictWhenTheContentOfTheOfferIsGone() throws Exception {
    market.pages.add(
        List.of(listing("v1", "180.00"), listing("v2", "120.00"), listing("v3", "99.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String good = offerId("v1");
    String bad = offerId("v2");

    judge(good, "{'version':0,'good':true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("SAVED"))
        .andExpect(jsonPath("$.reviewVersion").value(1));
    judge(
            good,
            "{'version':1,'good':true,'reasons':['RARE','GOOD_PRICE'],'item':'18 dark crash',"
                + "'most':200,'currency':'usd'}")
        .andExpect(jsonPath("$.verdict.reasons[0]").value("GOOD_PRICE"))
        .andExpect(jsonPath("$.verdict.most.currency").value("USD"));
    judge(good, "{'version':1,'good':false}").andExpect(status().isConflict());
    judge(bad, "{'version':0,'good':false,'reasons':['RARE']}")
        .andExpect(status().isUnprocessableContent());
    judge(bad, "{'version':0,'good':false,'reasons':['WRONG_ITEM']}").andExpect(status().isOk());
    decide(offerId("v3"), 0, "GOOD_DEAL", null).andExpect(status().isUnprocessableContent());

    owner(get(API + "/opportunities?shelf=NEW")).andExpect(jsonPath("$.total").value(1));
    owner(get(API + "/opportunities?shelf=GOOD_DEALS"))
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.items[0].id").value(good));
    owner(get(API + "/opportunities?shelf=NOT_DEALS"))
        .andExpect(jsonPath("$.items[0].state").value("DISMISSED"));
    owner(get(API + "/verdicts"))
        .andExpect(jsonPath("$.good").value(1))
        .andExpect(jsonPath("$.notGood").value(1))
        .andExpect(jsonPath("$.reasons.WRONG_ITEM").value(1));

    repository.forget("stub", Instant.now().plusSeconds(60), Instant.now());
    owner(get(API + "/opportunities/" + good))
        .andExpect(jsonPath("$.offer.removed").value(true))
        .andExpect(jsonPath("$.offer.title").doesNotExist())
        .andExpect(jsonPath("$.offer.verdict.item").value("18 dark crash"))
        .andExpect(jsonPath("$.offer.verdict.reasons.length()").value(2))
        .andExpect(jsonPath("$.decisions.length()").value(1))
        .andExpect(jsonPath("$.decisions[0].action").value("GOOD_DEAL"));

    decide(good, 2, "RESTORE", null).andExpect(status().isNoContent());
    owner(get(API + "/verdicts")).andExpect(jsonPath("$.good").value(0));
  }

  @Test
  void takesNoteOfAnOfferThatTheOwnerSent() throws Exception {
    market.pages.add(List.of(listing("p1", "75.00"), listing("p2", "90.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String offer = API + "/opportunities/" + offerId("p1");

    owner(get(offer + "/quote?price=50"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.price.amount").value(50.0));
    mvc.perform(get(offer + "/quote?price=0")).andExpect(status().isUnprocessableContent());
    owner(get(offer)).andExpect(jsonPath("$.offer.price.amount").value(75.0));

    send(put(offer + "/proposal"), "{'version':0,'amount':75}")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("scout_offer_too_high"));
    send(put(offer + "/proposal"), "{'version':0,'amount':50}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("CONTACTED"))
        .andExpect(jsonPath("$.proposal.amount.currency").value("USD"))
        .andExpect(jsonPath("$.proposal.answer").value("WAITING"));
    owner(get(API + "/opportunities?shelf=OFFERED")).andExpect(jsonPath("$.total").value(1));
    send(put(offer + "/proposal"), "{'version':0,'amount':55}").andExpect(status().isConflict());

    send(post(offer + "/proposal/answer"), "{'version':1,'accepted':false}")
        .andExpect(jsonPath("$.proposal.answer").value("DECLINED"));
    send(post(offer + "/proposal/answer"), "{'version':2,'accepted':true}")
        .andExpect(status().isConflict());
    send(put(offer + "/proposal"), "{'version':2,'amount':60}")
        .andExpect(jsonPath("$.proposal.amount.amount").value(60.0))
        .andExpect(jsonPath("$.proposal.answer").value("WAITING"));

    repository.forget("stub", Instant.now().plusSeconds(60), Instant.now());
    owner(get(offer))
        .andExpect(jsonPath("$.offer.removed").value(true))
        .andExpect(jsonPath("$.offer.proposal.amount.amount").value(60.0))
        .andExpect(jsonPath("$.decisions.length()").value(3));
    send(delete(offer + "/proposal?version=3"), "{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.proposal").doesNotExist())
        .andExpect(jsonPath("$.state").value("SAVED"));
    mvc.perform(put(offer + "/proposal")).andExpect(status().is4xxClientError());
  }

  private ResultActions judge(String offer, String json) throws Exception {
    return send(put(API + "/opportunities/" + offer + "/verdict"), json);
  }

  @Test
  void runsNothingThatIsPausedArchivedOrDoubled() throws Exception {
    String search = create(stub());
    String subscription = subscriptionOf(search);
    send(post(API + "/subscriptions/" + subscription + "/pause"), "{'version':0}")
        .andExpect(status().isNoContent());
    makeSubscriptionsDue();
    assertThat(scheduler.queueDue()).isZero();

    run(subscription).andExpect(status().isAccepted());
    run(subscription)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("scout_run_open"));
    worker.drain();

    send(post(API + "/search-definitions/" + search + "/archive"), "{'version':0}")
        .andExpect(status().isNoContent());
    run(subscription).andExpect(status().isConflict());
    owner(get(API + "/search-definitions")).andExpect(jsonPath("$.length()").value(0));
    owner(get(API + "/search-definitions?archived=true"))
        .andExpect(jsonPath("$[0].archived").value(true));

    send(post(API + "/search-definitions/" + search + "/restore"), "{'version':1}")
        .andExpect(status().isNoContent());
    owner(get(API + "/search-definitions/" + search))
        .andExpect(jsonPath("$.subscriptions[0].state").value("PAUSED"));
  }

  @Test
  void copiesASearchWithItsSourcesPaused() throws Exception {
    String search = create(stub());
    String copy =
        JsonPath.read(
            body(
                send(post(API + "/search-definitions/" + search + "/copy"), "{}")
                    .andExpect(status().isCreated())),
            "$.id");
    owner(get(API + "/search-definitions/" + copy))
        .andExpect(jsonPath("$.name").value("Dark crash (copy)"))
        .andExpect(jsonPath("$.subscriptions[0].state").value("PAUSED"));
  }

  @Test
  void leavesASourceAloneWhileItsKeysAreMissing() throws Exception {
    String search = create(stub());
    String subscription = subscriptionOf(search);
    market.ready = false;

    assertThat(scheduler.queueDue()).isZero();
    owner(get(API + "/search-definitions/" + search))
        .andExpect(jsonPath("$.subscriptions[0].lastOutcome").value("NOT_CONFIGURED"))
        .andExpect(jsonPath("$.subscriptions[0].providerReady").value(false));
    run(subscription)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("scout_provider_not_configured"));
    owner(get(API + "/providers"))
        .andExpect(jsonPath("$[?(@.key=='stub')].status").value("NOT_CONFIGURED"))
        .andExpect(jsonPath("$[?(@.key=='stub')].missingSettings[0]").value("STUB_KEY"));
    send(post(API + "/providers/stub/test"), "{}").andExpect(jsonPath("$.ok").value(false));
  }

  @Test
  void triesAgainWhenTheProviderIsBusyAndFinallyGivesUp() throws Exception {
    market.failure =
        new ProviderException(Kind.RATE_LIMITED, "scout_rate_limited", "Too many calls", null, 1);
    String search = create(stub());
    String subscription = subscriptionOf(search);
    run(subscription);
    worker.drain();
    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.items[0].status").value("RETRYING"))
        .andExpect(jsonPath("$.items[0].errorCode").value("scout_rate_limited"));

    for (int attempt = 2; attempt <= 5; attempt++) {
      jdbc.update(
          "update messaging.outbox set available_at = now() - interval '1 minute'"
              + " where topic = 'marketwatch.search'");
      worker.drain();
    }
    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.items[0].status").value("FAILED"))
        .andExpect(jsonPath("$.items[0].attempts").value(5));
    owner(get(API + "/search-definitions/" + search))
        .andExpect(jsonPath("$.subscriptions[0].consecutiveFailures").value(1));

    market.failure =
        new ProviderException(
            Kind.UNAUTHORIZED, "scout_unauthorized", "The keys don't work", null, 1);
    run(subscription);
    worker.drain();
    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.items[0].status").value("FAILED"))
        .andExpect(jsonPath("$.items[0].attempts").value(1))
        .andExpect(jsonPath("$.items[0].errorDetail").value("The keys don't work"));
  }

  @Test
  void stopsAtTheDailyLimitOfCalls() throws Exception {
    market.dailyCalls = 1;
    market.pages.add(List.of(listing("d1", "150.00")));
    market.pages.add(List.of(listing("d2", "150.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    owner(get(API + "/executions"))
        .andExpect(jsonPath("$.items[0].status").value("PARTIAL"))
        .andExpect(jsonPath("$.items[0].errorCode").value("scout_quota_reached"))
        .andExpect(jsonPath("$.items[0].newOffers").value(1));
    owner(get(API + "/providers")).andExpect(jsonPath("$[?(@.key=='stub')].callsToday").value(1));
  }

  @Test
  void hidesContentOlderThanTheProviderAllowsUntilItIsCheckedAgain() throws Exception {
    market.pages.add(List.of(listing("e1", "180.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String offer = offerId("e1");
    jdbc.update("update marketwatch.offer set last_checked_at = now() - interval '7 hours'");

    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.hidden").value(true))
        .andExpect(jsonPath("$.offer.title").doesNotExist())
        .andExpect(jsonPath("$.offer.price").doesNotExist())
        .andExpect(jsonPath("$.offer.url").value("https://market.example/item/e1"));
    owner(get(API + "/opportunities?shelf=STALE")).andExpect(jsonPath("$.total").value(1));

    market.lookup = listing("e1", "160.00");
    send(post(API + "/opportunities/" + offer + "/refresh"), "{}")
        .andExpect(status().isNoContent());
    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.hidden").value(false))
        .andExpect(jsonPath("$.offer.price.amount").value(160.0));

    market.lookup = null;
    send(post(API + "/opportunities/" + offer + "/refresh"), "{}")
        .andExpect(status().isNoContent());
    owner(get(API + "/opportunities?shelf=UNAVAILABLE")).andExpect(jsonPath("$.total").value(1));
  }

  @Test
  void quotesACymbalDeliveredInMexicoAndAsksEbayForShippingToLaredo() throws Exception {
    market.pages.add(List.of(listing("q1", "200.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String offer = offerId("q1");

    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.quote.status").value("QUOTED"))
        .andExpect(jsonPath("$.offer.quote.diameterInches").value(18.0))
        .andExpect(jsonPath("$.offer.quote.type").value("CRASH"))
        .andExpect(jsonPath("$.offer.quote.shippingFor").value("MX"))
        .andExpect(jsonPath("$.offer.quote.withoutShipping").value(true))
        .andExpect(jsonPath("$.offer.quote.importTaxPercent").value(19.0));

    market.lookup = listing("q1", "200.00");
    send(post(API + "/opportunities/" + offer + "/refresh"), "{}")
        .andExpect(status().isNoContent());
    assertThat(market.deliveredTo).isEqualTo(EstafetaRates.WAREHOUSE);

    send(
            put(API + "/opportunities/" + offer + "/quote"),
            "{'diameterInches':20,'grams':2500,'boxLength':55,'boxWidth':55,'boxHeight':8,"
                + "'madeIn':'us'}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quote.shippingForLaredo").value(true))
        .andExpect(jsonPath("$.quote.diameterFrom").value("OWNER"))
        .andExpect(jsonPath("$.quote.madeIn").value("US"))
        .andExpect(jsonPath("$.quote.total.amount").value(302.44));

    send(put(API + "/opportunities/" + offer + "/quote"), "{'boxLength':55}")
        .andExpect(status().isUnprocessableContent());

    jdbc.update("update marketwatch.offer set last_seen_at = now() - interval '40 days'");
    scheduler.forget();
    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.removed").value(true))
        .andExpect(jsonPath("$.offer.quote").doesNotExist());
    assertThat(
            jdbc.queryForObject(
                "select made_in from marketwatch.quote_correction where offer_id = ?::uuid",
                String.class,
                offer))
        .as("the owner's corrections stay when eBay's content goes")
        .isEqualTo("US");

    send(put(API + "/opportunities/" + offer + "/quote"), "{}").andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject("select count(*) from marketwatch.quote_correction", Integer.class))
        .isZero();
  }

  @Test
  void readsWhichCymbalAFindIsWithoutStoringTheDetails() throws Exception {
    market.pages.add(List.of(listing("r1", "200.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String reading = API + "/opportunities/" + offerId("r1") + "/reading";

    market.lookup = listing("r1", "190.00");
    market.details =
        new ItemDetails(Map.of("brand", "Zildjian", "model", "A Custom"), "One small crack");
    send(post(reading), "{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.manufacturer").value("Zildjian"))
        .andExpect(jsonPath("$.type").value("CRASH"))
        .andExpect(jsonPath("$.diameterInches").value(18.0))
        .andExpect(jsonPath("$.damage[0]").value("crack"));
    owner(get(API + "/opportunities/" + offerId("r1")))
        .andExpect(jsonPath("$.offer.price.amount").value(190.0));
    mvc.perform(post(reading)).andExpect(status().is4xxClientError());
  }

  @Test
  void quotesACymbalDescribedByHandWithoutStoringIt() throws Exception {
    send(
            post(API + "/quotes"),
            "{'price':200,'currency':'USD','shipping':25,'type':'RIDE','diameterInches':20,"
                + "'grams':2500,'boxLength':55,'boxWidth':55,'boxHeight':8,'madeIn':'US'}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total.amount").value(302.44))
        .andExpect(jsonPath("$.rates.warehouse").value("US 78041"));
    send(post(API + "/quotes"), "{'currency':'USD'}").andExpect(status().isUnprocessableContent());
    assertThat(jdbc.queryForObject("select count(*) from marketwatch.offer", Integer.class))
        .isZero();
  }

  @Test
  void forgetsProviderContentAfterItsRetentionButKeepsTheDecision() throws Exception {
    market.pages.add(List.of(listing("f1", "180.00")));
    run(subscriptionOf(create(stub())));
    worker.drain();
    String offer = offerId("f1");
    decide(offer, 0, "SAVE", null);
    jdbc.update("update marketwatch.offer set last_seen_at = now() - interval '40 days'");

    assertThat(scheduler.forget()).isEqualTo(1);
    owner(get(API + "/opportunities/" + offer))
        .andExpect(jsonPath("$.offer.removed").value(true))
        .andExpect(jsonPath("$.offer.title").doesNotExist())
        .andExpect(jsonPath("$.offer.state").value("SAVED"))
        .andExpect(jsonPath("$.snapshots.length()").value(0));
  }

  @Test
  void twoInstancesNeverTakeTheSameSubscription() throws Exception {
    create(stub());
    try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
      Callable<Integer> sweep = scheduler::queueDue;
      List<Future<Integer>> results = pool.invokeAll(List.of(sweep, sweep, sweep, sweep));
      int total = 0;
      for (Future<Integer> result : results) {
        total += result.get();
      }
      assertThat(total).isEqualTo(1);
    }
    assertThat(jdbc.queryForObject("select count(*) from marketwatch.execution", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void refusesWhatCanNotBeSearched() throws Exception {
    send(
            post(API + "/search-definitions"),
            "{'search':{'name':'Nothing','criteria':{'category':'DRUMS'}}}")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("scout_words_required"));
    send(post(API + "/search-definitions"), definition("'minPrice':300,'maxPrice':100", stub()))
        .andExpect(jsonPath("$.code").value("scout_price_range"));
    send(
            post(API + "/search-definitions"),
            definition(
                "",
                "{'provider':'stub','marketplace':'MOON','schedule':{'kind':'DAILY','at':'08:00','zone':'UTC'}}"))
        .andExpect(jsonPath("$.code").value("scout_marketplace_unknown"));
    send(
            post(API + "/search-definitions"),
            definition(
                "",
                "{'provider':'stub','settings':{'color':'green'},'schedule':{'kind':'DAILY','at':'08:00','zone':'UTC'}}"))
        .andExpect(jsonPath("$.code").value("stub_color"));
    send(
            post(API + "/search-definitions"),
            definition(
                "", "{'provider':'stub','schedule':{'kind':'EVERY_HOURS','hours':0,'zone':'UTC'}}"))
        .andExpect(jsonPath("$.code").value("scout_schedule_hours"));
    send(post(API + "/translation"), "{'category':'MICROPHONES','brand':'Shure','model':'SM7B'}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stub[0].criterion").value("KEYWORDS"));
    mvc.perform(get(API + "/overview").with(anonymous())).andExpect(status().isUnauthorized());
  }

  @Test
  void summarisesEverythingOnTheOverview() throws Exception {
    market.pages.add(List.of(listing("g1", "180.00")));
    String subscription = subscriptionOf(create(stub()));
    run(subscription);
    worker.drain();
    owner(get(API + "/overview"))
        .andExpect(jsonPath("$.activeSubscriptions").value(1))
        .andExpect(jsonPath("$.searches").value(1))
        .andExpect(jsonPath("$.offers.NEW").value(1))
        .andExpect(jsonPath("$.recentExecutions[0].status").value("SUCCEEDED"))
        .andExpect(
            jsonPath("$.providers[?(@.key=='stub')].lastExecution.status").value("SUCCEEDED"));
  }

  // Helpers

  private static String stub() {
    return "{'provider':'stub','schedule':{'kind':'EVERY_HOURS','hours':1,'zone':'UTC'}}";
  }

  private static String definition(String extraCriteria, String subscription) {
    String price = extraCriteria.isEmpty() ? "'maxPrice':220," : extraCriteria + ",";
    String criteria =
        "'category':'CYMBALS','brand':'Zildjian','model':'K Custom Dark Crash','size':'18 in',"
            + "'minCondition':'VERY_GOOD',"
            + price
            + "'currency':'USD','shipsToCountry':'MX'";
    return "{'search':{'name':'Dark crash','priority':'HIGH','criteria':{"
        + criteria
        + "}},'subscriptions':["
        + subscription
        + "]}";
  }

  private String create(String subscription) throws Exception {
    return JsonPath.read(
        body(
            send(post(API + "/search-definitions"), definition("", subscription))
                .andExpect(status().isCreated())),
        "$.id");
  }

  private String subscriptionOf(String search) throws Exception {
    return JsonPath.read(
        body(owner(get(API + "/search-definitions/" + search))), "$.subscriptions[0].id");
  }

  private String offerId(String externalId) {
    return jdbc.queryForObject(
        "select id::text from marketwatch.offer where external_id = ?", String.class, externalId);
  }

  private Integer cymbals() {
    return jdbc.queryForObject("select count(*) from collection.cymbal_asset", Integer.class);
  }

  private void makeSubscriptionsDue() {
    jdbc.update("update marketwatch.subscription set next_run_at = now() - interval '1 minute'");
  }

  private ResultActions run(String subscription) throws Exception {
    return send(post(API + "/subscriptions/" + subscription + "/run"), "{}");
  }

  private ResultActions decide(String offer, long version, String action, String reason)
      throws Exception {
    String why = reason == null ? "" : ",'reason':'" + reason + "'";
    return send(
        post(API + "/opportunities/" + offer + "/decisions"),
        "{'version':" + version + ",'action':'" + action + "'" + why + "}");
  }

  private ResultActions owner(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request).andExpect(status().isOk());
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String json) throws Exception {
    return mvc.perform(
        request
            .with(csrfCookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.replace('\'', '"')));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
