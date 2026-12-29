-- Which way up a photo is shown. The original file is never turned.
alter table media.asset
    add column orientation_status text not null default 'UNCHECKED'
        check (orientation_status in ('UNCHECKED', 'AUTOMATIC', 'UNCERTAIN', 'CONFIRMED')),
    -- By 180 degrees, on top of what the file itself says.
    add column turned boolean not null default false,
    add column orientation_certainty text
        check (orientation_certainty in ('HIGH', 'MEDIUM', 'LOW')),
    -- Version of the way in which the automatic answer was found.
    add column orientation_method integer,
    -- As the camera wrote it, from 1 to 8. Null: it wrote nothing, or the photo is from before.
    add column orientation_in_file integer;
