-- Whether a find is surely a cymbal, whatever its search was for. What is merely in doubt is neither
-- this nor set aside. Known finds are looked at again by the application.
alter table marketwatch.screening add column cymbal boolean not null default false;
