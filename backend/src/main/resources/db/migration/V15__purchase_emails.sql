-- Emails about purchases that were forwarded to the vault. A draft made from one has the same id.
-- The text of the email is only kept in that draft.
create table aiingestion.received_email (
    id           uuid primary key,
    -- What the service that receives the emails calls it. It may announce the same one repeatedly.
    provider_id  varchar(100) not null unique,
    received_at  timestamptz  not null,
    outcome      varchar(30)  not null,
    sender       varchar(320),
    subject      varchar(300),
    order_number varchar(60),
    -- Attachments that are not in the draft.
    left_out     integer      not null default 0
);
create index received_email_order_ix on aiingestion.received_email (order_number);
create index received_email_time_ix on aiingestion.received_email (received_at);
