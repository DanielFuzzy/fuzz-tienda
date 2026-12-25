-- What the owner has typed so far. Its format belongs to the frontend.
alter table aiingestion.session add column form varchar(60000);
