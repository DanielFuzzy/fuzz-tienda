-- Where eBay was asked the cost of shipping to, so that only a cost for Laredo counts (#138).
alter table marketwatch.offer
    add column shipping_to_country     varchar(2),
    add column shipping_to_postal_code varchar(12);

-- What the owner says about a find for its import quote. The owner's own data: it stays when the
-- content of the provider is removed.
create table marketwatch.quote_correction (
    offer_id        uuid primary key references marketwatch.offer on delete cascade,
    diameter_inches numeric(4, 1) check (diameter_inches between 4 and 40),
    weight_grams    integer check (weight_grams between 10 and 100000),
    box_length_cm   numeric(5, 1) check (box_length_cm > 0 and box_length_cm <= 300),
    box_width_cm    numeric(5, 1) check (box_width_cm > 0 and box_width_cm <= 300),
    box_height_cm   numeric(5, 1) check (box_height_cm > 0 and box_height_cm <= 300),
    made_in         varchar(2),
    changed_at      timestamptz not null,
    check ((box_length_cm is null) = (box_width_cm is null)
        and (box_width_cm is null) = (box_height_cm is null))
);
