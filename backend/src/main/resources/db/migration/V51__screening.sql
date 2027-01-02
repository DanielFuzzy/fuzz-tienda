-- Whether the provider lists the item as a cymbal (CYMBALS) or as something else (OTHER). Null when
-- it didn't say. Content of the provider, removed with the rest.
alter table marketwatch.offer add column listed_as varchar(20);

-- What the rules say about finds of searches for cymbals: a stand or a bag is set aside, and the owner
-- can bring it back. Worked out again whenever the find is seen or the rules change.
create table marketwatch.screening (
    offer_id     uuid primary key references marketwatch.offer on delete cascade,
    -- Why it is set aside, or null when it may be a cymbal.
    reason       varchar(30),
    -- The word of our own list that the title contains.
    word         varchar(40),
    -- Which version of the rules decided.
    rules        integer not null,
    -- When the owner said that it is a cymbal after all. Goes before any rule.
    confirmed_at timestamptz
);
