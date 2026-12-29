-- Sales from before the vault, which the owner approved one by one. They only support prices.
create table pricing.past_sale (
    id          uuid primary key,
    -- Refers to collection.cymbal_model. There is no cymbal in the collection for it.
    model_id    uuid           not null,
    -- What the owner called it.
    title       varchar(300)   not null,
    -- The row of the owner's list, so that the same row can't be saved twice.
    source_row  varchar(500)   not null,
    market      varchar(20)    not null,
    sold_on     date           not null,
    price       numeric(16, 4) not null check (price > 0),
    grade       varchar(20),
    bought_on   date,
    -- Null when it is unknown. In the currency of the market, like the price.
    paid        numeric(16, 4) check (paid > 0),
    recorded_at timestamptz    not null,
    removed_at  timestamptz
);
create index past_sale_model_ix on pricing.past_sale (model_id) where removed_at is null;
create unique index past_sale_row_ux on pricing.past_sale (source_row) where removed_at is null;
