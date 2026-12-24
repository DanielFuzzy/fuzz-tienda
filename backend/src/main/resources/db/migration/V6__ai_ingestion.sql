-- Files can arrive before their cymbal exists. They wait under an intake until the owner confirms.
alter table media.asset add column intake_id uuid;
alter table media.asset alter column cymbal_id drop not null;
alter table media.asset drop constraint asset_check1;
alter table media.asset add constraint asset_acquisition_check
    check (acquisition_id is null or kind = 'EVIDENCE');
alter table media.asset add constraint asset_owner_check
    check (intake_id is not null
        or (cymbal_id is not null and (kind <> 'EVIDENCE' or acquisition_id is not null)));
create index asset_intake_ix on media.asset (intake_id) where removed_at is null;

create schema aiingestion;

create table aiingestion.session (
    id          uuid primary key,
    status      varchar(20) not null,
    -- Listing text the owner pasted.
    source_text varchar(10000),
    failure     varchar(500),
    -- Who made the current proposals.
    analyzed_by varchar(100),
    created_at  timestamptz not null,
    -- Refers to collection.cymbal_asset. Set once the owner has confirmed.
    cymbal_id   uuid,
    version     bigint      not null,
    check ((status = 'CONFIRMED') = (cymbal_id is not null))
);

-- What was suggested and what the owner made of it. Suggestions never change; the review does.
create table aiingestion.proposal (
    id              uuid primary key,
    session_id      uuid          not null references aiingestion.session (id),
    position        integer       not null,
    field           varchar(30)   not null,
    value           varchar(4000) not null,
    confidence      varchar(10)   not null,
    -- The file it was read from, or null for the pasted text.
    media_id        uuid,
    evidence        varchar(500)  not null,
    review          varchar(10)   not null,
    confirmed_value varchar(4000),
    check ((review in ('ACCEPTED', 'EDITED')) = (confirmed_value is not null))
);
create index proposal_session_ix on aiingestion.proposal (session_id);
