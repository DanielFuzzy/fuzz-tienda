-- Money that went back after a payment, as Stripe confirms it (ADR 0063).
alter table orders.customer_order
    add column refunded numeric(16, 4) not null default 0 check (refunded >= 0),
    -- The customer's bank took the payment back, or tried to.
    add column dispute varchar(10) check (dispute in ('OPEN', 'WON', 'LOST')),
    -- When Stripe was asked, so that an older answer never replaces a newer one.
    add column returns_known_at timestamptz;
create unique index customer_order_payment_intent_uk on orders.customer_order (payment_intent_id);
