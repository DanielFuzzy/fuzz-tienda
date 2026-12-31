-- An agreed price that its client has paid in the shop (ADR 0063).
alter table bargaining.offer drop constraint offer_state_check;
alter table bargaining.offer add constraint offer_state_check
    check (state in ('PENDING', 'COUNTERED', 'ACCEPTED', 'DECLINED', 'WITHDRAWN', 'EXPIRED', 'LAPSED', 'BOUGHT'));
alter table bargaining.offer drop constraint offer_check;
alter table bargaining.offer add constraint offer_check
    check ((state in ('ACCEPTED', 'LAPSED', 'BOUGHT')) = (agreed is not null));
