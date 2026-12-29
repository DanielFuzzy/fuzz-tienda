-- The exact texts of the QR codes that were found in the original picture. Null when nobody has
-- looked, or when looking failed. Which label a cymbal has is only ever recorded in identity.qr_label.
alter table media.asset add column codes text[];
