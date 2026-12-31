-- What clients keep for themselves in the shop (ADR 0059): their favorites and their cart. Each
-- cymbal is one of a kind, so it is in a list once or not at all. The account and the cymbal are
-- plain ids, as foreign keys never cross schemas. An account that is deleted takes its rows along.
create schema shopping;

create table shopping.entry (
    account_id uuid        not null,
    list       varchar(10) not null check (list in ('FAVORITES', 'CART')),
    cymbal_id  uuid        not null,
    added_at   timestamptz not null,
    primary key (account_id, list, cymbal_id)
);
