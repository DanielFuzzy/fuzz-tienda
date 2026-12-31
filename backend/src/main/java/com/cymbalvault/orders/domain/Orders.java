package com.cymbalvault.orders.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port to where orders are kept. */
public interface Orders {

  /** Until the end of the transaction, one account starts one checkout at a time. */
  void lockAccount(UUID accountId);

  void add(CustomerOrder order);

  void save(CustomerOrder order);

  Optional<CustomerOrder> find(UUID id);

  /** Nobody else changes it until the end of the transaction. */
  Optional<CustomerOrder> findAndLock(UUID id);

  /** By Stripe's id of the payment. */
  Optional<CustomerOrder> ofPayment(String paymentIntentId);

  /** The one that the account can still pay. */
  Optional<CustomerOrder> payableOf(UUID accountId);

  /** The latest first. */
  List<CustomerOrder> of(UUID accountId);

  /** The latest first. */
  List<CustomerOrder> all();

  /** The account is gone. What was bought stays, and what was not bought forgets the person. */
  void forget(UUID accountId);

  /** Those whose end should be known by now, and that nobody has asked Stripe about lately. */
  List<UUID> overdue(Instant now, int most);

  void checked(UUID id, Instant now);

  /**
   * @return false when it was there already
   */
  boolean firstTime(String eventId, String type, Instant now);

  record Notice(UUID id, UUID orderId, NoticeKind kind, boolean done) {}

  /**
   * @return its id, or empty when there is one of this kind already
   */
  Optional<UUID> addNotice(UUID orderId, NoticeKind kind, Instant now);

  Optional<Notice> notice(UUID id);

  void noticeDone(UUID id, Instant now);
}
