-- Price offers of clients on used cymbals (ADR 0061). The account and the cymbal are plain ids, as
-- foreign keys never cross schemas. What the cymbal was called and what it asked are kept as they
-- were when the offer came, so that the history stays readable after the cymbal is gone.
create schema bargaining;

-- One row: whether the shop takes offers at all, and how low they may go.
create table bargaining.setting (
    id              smallint    primary key default 1 check (id = 1),
    enabled         boolean     not null,
    minimum_percent smallint    not null check (minimum_percent between 1 and 99),
    updated_at      timestamptz not null,
    updated_by      varchar(320)
);
insert into bargaining.setting (enabled, minimum_percent, updated_at) values (false, 70, now());

-- Cymbals whose price is fixed: no offers, even when the shop takes them.
create table bargaining.fixed_price (
    cymbal_id uuid        primary key,
    fixed_at  timestamptz not null,
    fixed_by  varchar(320)
);

create table bargaining.offer (
    id            uuid          primary key,
    account_id    uuid          not null,
    cymbal_id     uuid          not null,
    cymbal_name   varchar(300)  not null,
    asked         numeric(12,2) not null check (asked > 0),
    currency      char(3)       not null,
    amount        numeric(12,2) not null check (amount > 0),
    message       varchar(500),
    state         varchar(10)   not null
        check (state in ('PENDING', 'COUNTERED', 'ACCEPTED', 'DECLINED', 'WITHDRAWN', 'EXPIRED', 'LAPSED')),
    counter       numeric(12,2) check (counter > 0),
    reply         varchar(500),
    agreed        numeric(12,2) check (agreed > 0),
    created_at    timestamptz   not null,
    answered_at   timestamptz,
    answered_by   varchar(320),
    -- Until when the open offer waits, or until when the agreed price holds.
    expires_at    timestamptz   not null,
    version       integer       not null default 0,
    check ((state = 'ACCEPTED' or state = 'LAPSED') = (agreed is not null))
);
create index offer_by_account on bargaining.offer (account_id, created_at desc);
create index offer_by_cymbal on bargaining.offer (cymbal_id);
create index offer_open on bargaining.offer (expires_at) where state in ('PENDING', 'COUNTERED', 'ACCEPTED');
-- One open offer of a client for a cymbal at a time.
create unique index offer_one_open on bargaining.offer (account_id, cymbal_id)
    where state in ('PENDING', 'COUNTERED');
-- One agreed price for a cymbal at a time.
create unique index offer_one_agreed on bargaining.offer (cymbal_id) where state = 'ACCEPTED';
