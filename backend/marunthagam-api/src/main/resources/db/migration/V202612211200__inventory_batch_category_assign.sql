-- inventory: give a batch a batch category (IJX-03) so stock can be grouped for reporting. The batch category master
-- (V202612161130) is the list; this adds the optional link. A batch has at most one category; none is allowed (stock with
-- no category is its own line in the report). The composite foreign key keeps the category in the batch's own tenant.
-- A category is never deleted (only made inactive), so a link never dangles.
alter table batch add column batch_category_id uuid;
alter table batch add constraint fk_batch_batch_category foreign key (batch_category_id, tenant_id)
    references batch_category (id, tenant_id);
create index ix_batch_tenant_category on batch (tenant_id, batch_category_id) where batch_category_id is not null;
