-- POS-28: persist optional POS line columns on each existing counter.
alter table counter
    add column visible_line_columns integer not null default 127,
    add constraint ck_counter_visible_line_columns check (visible_line_columns between 0 and 127);
