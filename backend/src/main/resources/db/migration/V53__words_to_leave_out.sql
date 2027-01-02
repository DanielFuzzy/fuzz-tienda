-- Words of the owner that a find of this search must not have in its title, one on each line.
alter table marketwatch.search_definition add column left_out varchar(1500) not null default '';
