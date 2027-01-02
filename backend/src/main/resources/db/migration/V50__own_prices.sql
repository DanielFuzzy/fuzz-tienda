-- What the owner says a find would sell for, in place of an estimate. The owner's own figure, with
-- what the cymbal is as far as it was known, so that it also helps with similar finds later.
create table pricing.own_price (
    -- Refers to marketwatch.offer. Contexts do not share constraints.
    id              uuid primary key,
    market          varchar(20)    not null,
    price           numeric(16, 4) not null check (price > 0),
    manufacturer    varchar(120),
    product_line    varchar(120),
    model_name      varchar(120),
    type            varchar(20),
    diameter_inches numeric(5, 2),
    set_at          timestamptz    not null
);
