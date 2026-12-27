-- What the owner said about the suggestions, for the next look at the photos.
alter table aiingestion.session add column note varchar(8000);

-- Whether the groups are taken over as they are found, because the owner checks every cymbal anyway.
alter table aiingestion.batch add column automatic boolean not null default false;
