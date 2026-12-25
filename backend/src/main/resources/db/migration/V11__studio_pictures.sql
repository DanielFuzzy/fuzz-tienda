-- Studio pictures are made by the vault from another picture, which stays as it is.
alter table media.asset add column derived_from_id uuid references media.asset (id);
alter table media.asset add constraint asset_derived_check
    check ((kind = 'STUDIO') = (derived_from_id is not null));
create index asset_derived_ix on media.asset (derived_from_id) where removed_at is null;
