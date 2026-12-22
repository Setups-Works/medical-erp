-- sales: order -> pick list -> invoice with partial fulfilment and backorders (WHS-02, /sales/orders?status=pending). An invoice raised
-- from a confirmed sales order remembers the order and, per line, the order line it fulfils; what is still pending on an order line is
-- ordered (+ free) minus what its live (not cancelled) invoice lines hold. A line billed as the free quantity of the order line is
-- flagged so paid and free are counted apart. Nothing is stored about the backorder itself: it is the difference, worked out when read.
alter table sales_invoice add column sales_order_id uuid;
alter table sales_invoice add constraint fk_sales_invoice_order foreign key (sales_order_id, tenant_id) references sales_order (id, tenant_id);
create index ix_sales_invoice_order on sales_invoice (tenant_id, sales_order_id) where sales_order_id is not null;

alter table sales_line add column order_line_id uuid;
alter table sales_line add column order_free boolean not null default false;
alter table sales_line add constraint ck_sales_line_order_free check (not order_free or order_line_id is not null);
create index ix_sales_line_order_line on sales_line (tenant_id, order_line_id) where order_line_id is not null;

insert into permission (code, description) values
    ('sales.order.fulfil', 'See the pick list of a confirmed order and raise an invoice from it (partial fulfilment)');
insert into role_permission (role, permission_code)
select r.role, 'sales.order.fulfil' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role);
