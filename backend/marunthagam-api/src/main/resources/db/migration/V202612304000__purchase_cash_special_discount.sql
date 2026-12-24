-- Cash and special discount on a purchase line (PTY-27), kept on the document like the sales line.
alter table purchase_line
    add column if not exists cash_discount_pct    numeric(7,4) not null default 0,
    add column if not exists special_discount_pct numeric(7,4) not null default 0,
    add constraint ck_purchase_line_cash_special check (cash_discount_pct between 0 and 100 and special_discount_pct between 0 and 100);
