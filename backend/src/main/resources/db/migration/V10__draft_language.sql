-- The language of the owner. What was seen in the photos is described in it.
alter table aiingestion.session add column language varchar(20) not null default 'ENGLISH';
