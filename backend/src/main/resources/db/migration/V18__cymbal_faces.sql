-- When the cut-out of an accepted photo was stored as the face of its cymbal. Null: not yet.
alter table studio.photo add column face_at timestamptz;

-- Photos that were accepted before this version get their face now.
insert into messaging.outbox (id, topic, subject_id, created_at, available_at)
select gen_random_uuid(), 'studio.face', id, now(), now()
from studio.photo
where status in ('ACCEPTED', 'COMPOSING', 'COMPOSED', 'READY') and view in ('FRONT', 'BACK');
