create schema currency;

-- One row at most. No row means that the owner has not chosen a reporting currency yet.
create table currency.setting (
    only_row           boolean primary key default true check (only_row),
    reporting_currency char(3) not null
);

-- Published rates never change, so each is fetched once. The rate date can be earlier than the day
-- asked for, because nothing is published on weekends.
create table currency.rate (
    from_currency char(3)         not null,
    to_currency   char(3)         not null,
    asked_for     date            not null,
    rate          numeric(24, 12) not null check (rate > 0),
    rate_date     date            not null,
    source        varchar(200)    not null,
    primary key (from_currency, to_currency, asked_for)
);

create schema acquisition;

-- What was paid, in the currency it was paid in. Conversions never touch these amounts.
create table acquisition.record (
    id                   uuid primary key,
    -- Refers to collection.cymbal_asset. No foreign key, because contexts do not share constraints.
    cymbal_id            uuid        not null,
    source               varchar(30) not null,
    source_name          varchar(200),
    acquired_on          date,
    currency             char(3),
    price                numeric(16, 4) check (price >= 0),
    shipping             numeric(16, 4) check (shipping >= 0),
    fees_and_taxes       numeric(16, 4) check (fees_and_taxes >= 0),
    seller               varchar(300),
    listing_url          varchar(2000),
    advertised_condition varchar(1000),
    notes                varchar(2000),
    recorded_at          timestamptz not null,
    removed_at           timestamptz,
    version              bigint      not null,
    check (currency is not null or coalesce(price, shipping, fees_and_taxes) is null)
);
create index record_cymbal_ix on acquisition.record (cymbal_id) where removed_at is null;

-- The total in another currency, with everything needed to check it. It counts only while the
-- source columns still match the record. Either the result or the problem is present.
create table acquisition.conversion (
    acquisition_id  uuid           not null references acquisition.record (id),
    source_amount   numeric(16, 4) not null,
    source_currency char(3)        not null,
    acquired_on     date,
    target_currency char(3)        not null,
    target_amount   numeric(20, 4),
    rate            numeric(24, 12) check (rate > 0),
    rate_date       date,
    rate_source     varchar(200),
    problem         varchar(300),
    primary key (acquisition_id, target_currency),
    check (problem is not null
        or (target_amount is not null and rate is not null and rate_source is not null))
);

-- Evidence such as receipts belongs to an acquisition as well as to its cymbal.
alter table media.asset add column acquisition_id uuid;
alter table media.asset add check ((kind = 'EVIDENCE') = (acquisition_id is not null));
create index asset_acquisition_ix on media.asset (acquisition_id) where removed_at is null;
