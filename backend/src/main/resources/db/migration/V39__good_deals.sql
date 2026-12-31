-- Whether the owner finds an offer a good deal, and why. These are the owner's own words and choices,
-- never copied from the provider, so they stay when the content of the offer has to be removed.
alter table marketwatch.review
    add column good_deal        boolean,
    add column verdict_reasons  varchar(300)   not null default '',
    add column verdict_item     varchar(200),
    add column verdict_most     numeric(14, 2),
    add column verdict_currency varchar(3),
    add column judged_at        timestamptz,
    add constraint review_verdict_whole check ((good_deal is null) = (judged_at is null)),
    add constraint review_verdict_amount
        check ((verdict_most is null) = (verdict_currency is null) and verdict_most > 0);

create index review_verdict on marketwatch.review (good_deal, judged_at desc) where good_deal is not null;
