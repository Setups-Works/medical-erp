-- PLT-02 / NAV-01 / DSH-01: the firm's edition (Retail, Wholesale or both) decides which menus and landing page a
-- business gets. Until now every firm silently kept the column default BOTH, whatever business type its owner picked in
-- set-up, so a retailer was shown the wholesale menus.

-- Which edition a landing rule belongs to; null = every edition.
alter table dashboard_landing add column edition varchar(20);
alter table dashboard_landing add constraint ck_dashboard_landing_edition check (edition is null or edition in ('RETAIL', 'WHOLESALE'));
update dashboard_landing set edition = 'WHOLESALE' where route in ('/dashboard/wholesale', '/wholesale/salesman-orders');
update dashboard_landing set edition = 'RETAIL' where route = '/sales/pos';
insert into dashboard_landing (sort_order, permission_code, route, edition) values (7, 'sales.invoice.create', '/wholesale/billing', 'WHOLESALE');

-- Main firms still on the default take the edition of the licences their business type needs (business_type_licence): a
-- retail licence only = RETAIL, a wholesale licence only = WHOLESALE. A business that has already used the other side
-- keeps BOTH, so no page holding its documents disappears. The owner can change it at any time under Firms.
with side as (
    select business_type, max(case licence_kind when 'DRUG_RETAIL' then 'RETAIL' when 'DRUG_WHOLESALE' then 'WHOLESALE' end) as edition
      from business_type_licence
     where licence_kind in ('DRUG_RETAIL', 'DRUG_WHOLESALE')
     group by business_type
    having count(distinct licence_kind) = 1
)
update company c
   set edition = side.edition, version = c.version + 1, updated_at = now()
  from tenant t
  join side on side.business_type = t.business_type
 where t.id = c.tenant_id
   and c.is_primary
   and c.edition = 'BOTH'
   and not (side.edition = 'RETAIL' and (
            exists (select 1 from sales_order o where o.tenant_id = c.tenant_id)
         or exists (select 1 from delivery_challan d where d.tenant_id = c.tenant_id)
         or exists (select 1 from sales_invoice i where i.tenant_id = c.tenant_id and i.sale_type = 'WHOLESALE')))
   and not (side.edition = 'WHOLESALE'
        and exists (select 1 from sales_invoice i where i.tenant_id = c.tenant_id and i.sale_type = 'RETAIL'));
