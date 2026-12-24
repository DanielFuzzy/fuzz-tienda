create schema valuation;

-- What somebody thought a cymbal was worth on a day. Never edited, only removed when it was a mistake.
create table valuation.estimate (
    id          uuid primary key,
    -- Refers to collection.cymbal_asset. No foreign key, because contexts do not share constraints.
    cymbal_id   uuid           not null,
    amount      numeric(16, 4) not null check (amount >= 0),
    currency    char(3)        not null,
    valued_on   date           not null,
    method      varchar(30)    not null,
    confidence  varchar(10)    not null,
    notes       varchar(2000),
    recorded_at timestamptz    not null,
    removed_at  timestamptz
);
create index estimate_cymbal_ix on valuation.estimate (cymbal_id) where removed_at is null;

-- Listings the estimate is based on, each in its own currency.
create table valuation.market_listing (
    estimate_id uuid           not null references valuation.estimate (id),
    position    smallint       not null,
    title       varchar(300)   not null,
    url         varchar(2000),
    kind        varchar(10)    not null,
    price       numeric(16, 4) not null check (price >= 0),
    currency    char(3)        not null,
    seen_on     date           not null,
    primary key (estimate_id, position)
);

-- The estimate in another currency. Either the result or the problem is present.
create table valuation.conversion (
    estimate_id     uuid    not null references valuation.estimate (id),
    target_currency char(3) not null,
    target_amount   numeric(20, 4),
    rate            numeric(24, 12) check (rate > 0),
    rate_date       date,
    rate_source     varchar(200),
    problem         varchar(300),
    primary key (estimate_id, target_currency),
    check (problem is not null
        or (target_amount is not null and rate is not null and rate_source is not null))
);
