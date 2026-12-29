create schema pricing;

-- What was spent on a cymbal after buying it, such as a repair, in the currency it was paid in.
create table pricing.expense (
    id          uuid primary key,
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id   uuid           not null,
    spent_on    date           not null,
    purpose     varchar(200)   not null,
    amount      numeric(16, 4) not null check (amount > 0),
    currency    char(3)        not null,
    recorded_at timestamptz    not null,
    removed_at  timestamptz
);
create index expense_cymbal_ix on pricing.expense (cymbal_id) where removed_at is null;

-- What selling usually costs in a market, and what a sale should bring in. Amounts are in the
-- currency of the market. Null means that the owner has not said it.
create table pricing.market_rules (
    market                 varchar(20) primary key,
    fee_percent            numeric(5, 2) check (fee_percent between 0 and 99),
    shipping               numeric(16, 4) check (shipping >= 0),
    other_costs            numeric(16, 4) check (other_costs >= 0),
    minimum_profit         numeric(16, 4) check (minimum_profit >= 0),
    minimum_margin_percent numeric(5, 2) check (minimum_margin_percent between 0 and 99)
);
