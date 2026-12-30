-- What a used cymbal is worth as a part of the price of a new one, for models without used prices.
alter table pricing.market_rules
    add column used_percent numeric(5, 2) not null default 70 check (used_percent between 1 and 99);

-- Earlier searches never looked for the price of a new one, so they are no reason to wait.
alter table pricing.market_search
    add column new_ones_too boolean not null default false;
