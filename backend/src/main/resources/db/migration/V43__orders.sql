-- Purchases in the shop, paid on Stripe's own page (ADR 0061).

-- A cymbal that somebody is paying for. It is one of a kind, so the primary key is what keeps two
-- people from buying it. It stays until the order says how the payment ended: the time only tells
-- until when that should be known.
create table sales.hold (
    cymbal_id  uuid        primary key,
    -- Refers to orders.customer_order. Contexts do not share constraints.
    order_id   uuid        not null,
    held_at    timestamptz not null,
    expires_at timestamptz not null
);
create index hold_order_idx on sales.hold (order_id);

create schema orders;

create table orders.customer_order (
    id                  uuid           primary key,
    number              varchar(20)    not null unique,
    -- Refers to access.account. Null once the account is deleted.
    account_id          uuid,
    contact_email       varchar(320),
    contact_name        varchar(200),
    language            varchar(5)     not null,
    -- False for orders made with the test keys of Stripe, which bring no money.
    live                boolean        not null,
    currency            char(3)        not null,
    subtotal            numeric(16, 4) not null check (subtotal > 0),
    -- Null means not known, which is not zero.
    shipping            numeric(16, 4) check (shipping >= 0),
    tax                 numeric(16, 4) check (tax >= 0),
    -- What Stripe was asked to collect.
    total               numeric(16, 4) not null check (total > 0),
    payment             varchar(20)    not null
        check (payment in ('STARTING', 'OPEN', 'PROCESSING', 'PAID', 'FAILED', 'EXPIRED')),
    problem             varchar(30) check (problem in ('AMOUNT_DIFFERS', 'CYMBAL_NOT_AVAILABLE')),
    session_id          varchar(255) unique,
    session_url         text,
    payment_intent_id   varchar(255),
    checkout_expires_at timestamptz    not null,
    created_at          timestamptz    not null,
    paid_at             timestamptz,
    checked_at          timestamptz,
    ship_name           varchar(300),
    ship_phone          varchar(60),
    -- One line of the address in each.
    ship_address        text[]         not null default '{}',
    carrier             varchar(100),
    tracking            varchar(100),
    tracking_url        varchar(2000),
    shipped_at          timestamptz,
    check ((payment = 'PAID') = (paid_at is not null))
);
create index customer_order_account_idx on orders.customer_order (account_id, created_at desc);
create index customer_order_payment_idx on orders.customer_order (payment, checkout_expires_at);
-- A second tap continues the same checkout.
create unique index customer_order_open_uk on orders.customer_order (account_id)
    where payment in ('STARTING', 'OPEN');

-- What was bought, as it was then. Never changed.
create table orders.line (
    order_id   uuid           not null references orders.customer_order (id),
    position   integer        not null,
    cymbal_id  uuid           not null,
    name       varchar(300)   not null,
    unit_price numeric(16, 4) not null check (unit_price > 0),
    quantity   integer        not null check (quantity = 1),
    photo_id   uuid,
    primary key (order_id, position),
    unique (order_id, cymbal_id)
);

-- Stripe repeats what it announces until somebody answers. Each announcement counts once.
create table orders.stripe_event (
    id          varchar(255) primary key,
    type        varchar(100) not null,
    received_at timestamptz  not null
);

-- Each email about an order, once.
create table orders.notice (
    id         uuid        primary key,
    order_id   uuid        not null references orders.customer_order (id),
    kind       varchar(20) not null,
    created_at timestamptz not null,
    done_at    timestamptz,
    unique (order_id, kind)
);
