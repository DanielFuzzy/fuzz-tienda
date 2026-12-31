-- Gear Scout: searches for musical equipment that the owner might buy, on outside marketplaces.
-- Nothing here refers to the collection: a find is never a cymbal of the vault. See ADR 0055.
create schema marketwatch;

-- What the owner looks for, the same for every marketplace.
create table marketwatch.search_definition (
    id                   uuid primary key,
    name                 varchar(120) not null,
    notes                varchar(2000),
    priority             varchar(10)  not null,
    category             varchar(40)  not null,
    keywords             varchar(200),
    brand                varchar(80),
    model                varchar(120),
    size                 varchar(40),
    min_condition        varchar(20),
    min_price            numeric(14, 2) check (min_price >= 0),
    max_price            numeric(14, 2) check (max_price >= 0),
    currency             varchar(3),
    item_country         varchar(2),
    ships_to_country     varchar(2),
    ships_to_postal_code varchar(12),
    -- Comma separated, empty for any.
    buying_formats       varchar(60)  not null default '',
    archived_at          timestamptz,
    created_at           timestamptz  not null,
    updated_at           timestamptz  not null,
    version              bigint       not null,
    check (min_price is null or max_price is null or min_price <= max_price),
    check ((min_price is null and max_price is null) or currency is not null)
);

-- One search on one marketplace, with its own schedule.
create table marketwatch.subscription (
    id                   uuid primary key,
    definition_id        uuid         not null references marketwatch.search_definition,
    provider             varchar(30)  not null,
    marketplace          varchar(40)  not null,
    settings             jsonb        not null default '{}',
    schedule_kind        varchar(20)  not null,
    schedule_hours       integer check (schedule_hours between 1 and 23),
    schedule_at          time,
    time_zone            varchar(60)  not null,
    state                varchar(20)  not null,
    next_run_at          timestamptz  not null,
    last_run_at          timestamptz,
    last_success_at      timestamptz,
    last_outcome         varchar(30),
    consecutive_failures integer      not null default 0,
    created_at           timestamptz  not null,
    updated_at           timestamptz  not null,
    version              bigint       not null
);

create index subscription_due on marketwatch.subscription (next_run_at) where state = 'ACTIVE';
create index subscription_of_definition on marketwatch.subscription (definition_id);

-- One attempt to search, scheduled or asked for.
create table marketwatch.execution (
    id              uuid primary key,
    subscription_id uuid         not null references marketwatch.subscription,
    definition_id   uuid         not null,
    provider        varchar(30)  not null,
    marketplace     varchar(40)  not null,
    trigger         varchar(20)  not null,
    status          varchar(20)  not null,
    queued_at       timestamptz  not null,
    started_at      timestamptz,
    finished_at     timestamptz,
    attempts        integer      not null default 0,
    pages           integer      not null default 0,
    found           integer      not null default 0,
    new_offers      integer      not null default 0,
    updated_offers  integer      not null default 0,
    duplicates      integer      not null default 0,
    rejected        integer      not null default 0,
    calls           integer      not null default 0,
    quota_remaining integer,
    -- Our own code and sentence. Never text of the provider and never a key.
    error_code      varchar(60),
    error_detail    varchar(300),
    retry_at        timestamptz,
    -- Criteria the provider could only approximate or not use, at the time of the run.
    criteria_notes  jsonb        not null default '[]'
);

-- At most one run of a subscription at a time, whoever asks for it.
create unique index execution_one_open on marketwatch.execution (subscription_id)
    where status in ('QUEUED', 'RUNNING', 'RETRYING');
create index execution_latest on marketwatch.execution (queued_at desc);
create index execution_of_subscription on marketwatch.execution (subscription_id, queued_at desc);

-- A listing or offer of an outside provider, as the provider described it. The owner's decisions are
-- kept apart, in review and decision.
create table marketwatch.offer (
    id                 uuid primary key,
    provider           varchar(30)   not null,
    marketplace        varchar(40)   not null,
    external_id        varchar(200)  not null,
    url                varchar(2000),
    title              varchar(300),
    image_url          varchar(2000),
    category           varchar(40),
    condition          varchar(20),
    condition_text     varchar(120),
    price              numeric(14, 2),
    currency           varchar(3),
    shipping_cost      numeric(14, 2),
    shipping_currency  varchar(3),
    buying_formats     varchar(60)   not null default '',
    item_country       varchar(2),
    listed_at          timestamptz,
    ends_at            timestamptz,
    availability       varchar(20)   not null,
    first_seen_at      timestamptz   not null,
    last_seen_at       timestamptz   not null,
    last_checked_at    timestamptz   not null,
    first_execution_id uuid,
    -- When the content of the provider was removed because it may not be kept longer.
    content_removed_at timestamptz,
    unique (provider, marketplace, external_id)
);

create index offer_seen on marketwatch.offer (last_seen_at);

-- Which searches found which offer.
create table marketwatch.sighting (
    offer_id          uuid        not null references marketwatch.offer on delete cascade,
    subscription_id   uuid        not null references marketwatch.subscription,
    first_seen_at     timestamptz not null,
    last_seen_at      timestamptz not null,
    last_execution_id uuid        not null,
    primary key (offer_id, subscription_id)
);

create index sighting_of_subscription on marketwatch.sighting (subscription_id);

-- Price and availability over time, only where the provider allows keeping them.
create table marketwatch.snapshot (
    id                uuid primary key,
    offer_id          uuid          not null references marketwatch.offer on delete cascade,
    observed_at       timestamptz   not null,
    price             numeric(14, 2),
    currency          varchar(3),
    shipping_cost     numeric(14, 2),
    shipping_currency varchar(3),
    availability      varchar(20)   not null
);

create index snapshot_of_offer on marketwatch.snapshot (offer_id, observed_at desc);

-- What the owner thinks of an offer now.
create table marketwatch.review (
    offer_id   uuid primary key references marketwatch.offer on delete cascade,
    state      varchar(20)   not null,
    note       varchar(2000),
    changed_at timestamptz   not null,
    version    bigint        not null
);

create index review_state on marketwatch.review (state, changed_at desc);

-- Every decision of the owner, never changed.
create table marketwatch.decision (
    id         uuid primary key,
    offer_id   uuid          not null references marketwatch.offer on delete cascade,
    action     varchar(20)   not null,
    reason     varchar(500),
    decided_at timestamptz   not null
);

create index decision_of_offer on marketwatch.decision (offer_id, decided_at);

-- Calls to a provider, by day in UTC, as far as they are known.
create table marketwatch.usage (
    provider varchar(30) not null,
    day      date        not null,
    calls    integer     not null,
    primary key (provider, day)
);
