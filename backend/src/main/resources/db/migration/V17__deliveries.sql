-- The way of a purchase to the owner. Without a row nobody follows it, as with everything that was
-- already here when it was recorded.
create table acquisition.delivery (
    acquisition_id  uuid primary key references acquisition.record (id),
    shipped         boolean not null,
    -- What the seller or carrier announced. The first day is null when only the last is known.
    expected_from   date,
    expected_by     date,
    carrier         varchar(100),
    tracking_number varchar(100),
    -- Null until the owner says that it is here.
    arrived_on      date,
    check (expected_from is null or (expected_by is not null and expected_from <= expected_by))
);
create index delivery_open_ix on acquisition.delivery (acquisition_id) where arrived_on is null;

-- What the owner usually adds to the purchase cost when selling, in percent.
alter table sales.setup add column margin_percent integer
    check (margin_percent between 0 and 1000);
