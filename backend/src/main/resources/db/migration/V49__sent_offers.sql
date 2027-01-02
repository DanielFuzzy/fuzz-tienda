-- The offer that the owner sent to the seller on the marketplace, and what the seller answered. The
-- owner's own words: nothing is sent from here, and it stays when the content of the provider goes.
create table marketwatch.proposal (
    offer_id    uuid primary key references marketwatch.offer on delete cascade,
    amount      numeric(14, 2) not null check (amount > 0),
    currency    varchar(3)     not null,
    sent_at     timestamptz    not null,
    answer      varchar(10)    not null check (answer in ('WAITING', 'ACCEPTED', 'DECLINED')),
    answered_at timestamptz,
    check ((answer = 'WAITING') = (answered_at is null))
);
