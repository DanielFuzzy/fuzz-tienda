-- What a sale really brought in. It belongs to the cymbal, because many are sold without a listing.
create table sales.sale (
    id          uuid primary key,
    -- Refers to collection.cymbal_asset. Contexts do not share constraints.
    cymbal_id   uuid           not null,
    -- The listing that ended with this sale, if there was one.
    listing_id  uuid references sales.listing (id),
    sold_on     date           not null,
    currency    char(3)        not null,
    price       numeric(16, 4) not null check (price > 0),
    -- What the owner paid for selling, in the same currency. Null means unknown, which is not zero.
    fees        numeric(16, 4) check (fees >= 0),
    shipping    numeric(16, 4) check (shipping >= 0),
    other_costs numeric(16, 4) check (other_costs >= 0),
    note        varchar(1000),
    recorded_at timestamptz    not null,
    removed_at  timestamptz,
    version     bigint         not null
);
-- The same sale is not entered twice. A cymbal that came back can be sold again on another day.
create unique index sale_day_uk on sales.sale (cymbal_id, sold_on) where removed_at is null;

-- Every price that was asked. Rows are only added.
create table sales.asking_price (
    number     bigint generated always as identity primary key,
    listing_id uuid           not null references sales.listing (id) on delete cascade,
    price      numeric(14, 4) not null check (price > 0),
    currency   char(3)        not null,
    -- Whether the owner stood by it, or only wrote it into a draft.
    approved   boolean        not null,
    at         timestamptz    not null
);
create index asking_price_ix on sales.asking_price (listing_id);

-- Earlier prices were overwritten and are lost. The history starts with the present ones.
insert into sales.asking_price (listing_id, price, currency, approved, at)
select id, price, currency, status not in ('DRAFT', 'REMOVED'), updated_at
from sales.listing
where price is not null
order by updated_at;
