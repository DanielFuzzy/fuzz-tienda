-- The way of an eBay purchase through Laredo to the owner (ADR 0067). It begins before there is a
-- cymbal in the vault, so it stands apart from acquisition.delivery. All amounts in US dollars,
-- null while they are not known.
create schema imports;

create table imports.journey (
    id                  uuid primary key,
    -- The find of Gear Scout it began with. One find is bought once.
    offer_id            uuid unique,
    name                varchar(200) not null,
    order_number        varchar(100),
    note                varchar(2000),
    -- What the quote said on the day of the purchase. Never changed afterwards.
    expected_price      numeric(12, 2) check (expected_price >= 0),
    expected_shipping   numeric(12, 2) check (expected_shipping >= 0),
    expected_sales_tax  numeric(12, 2) check (expected_sales_tax >= 0),
    expected_fee        numeric(12, 2) check (expected_fee >= 0),
    expected_import_tax numeric(12, 2) check (expected_import_tax >= 0),
    expected_iva        numeric(12, 2) check (expected_iva >= 0),
    -- What was really paid.
    price               numeric(12, 2) not null check (price >= 0),
    shipping            numeric(12, 2) check (shipping >= 0),
    sales_tax           numeric(12, 2) check (sales_tax >= 0),
    fee                 numeric(12, 2) check (fee >= 0),
    import_tax          numeric(12, 2) check (import_tax >= 0),
    iva                 numeric(12, 2) check (iva >= 0),
    other               numeric(12, 2) check (other >= 0),
    carrier             varchar(100),
    tracking_number     varchar(100),
    operation_number    varchar(100),
    estafeta_number     varchar(100),
    receipt_asked_on    date,
    receipt_sent_on     date,
    cymbal_id           uuid,
    cancelled_on        date,
    cancel_reason       varchar(500),
    created_at          timestamptz not null,
    version             bigint not null default 0,
    check (receipt_sent_on is null or receipt_asked_on is not null),
    check ((cancelled_on is null) or (cymbal_id is null))
);

create table imports.step (
    journey_id uuid not null references imports.journey on delete cascade,
    step       varchar(20) not null check (step in ('BOUGHT', 'SHIPPED', 'IN_LAREDO', 'CHARGED',
        'PAID', 'IN_MEXICO', 'DELIVERED', 'REGISTERED')),
    done_on    date not null,
    primary key (journey_id, step)
);
