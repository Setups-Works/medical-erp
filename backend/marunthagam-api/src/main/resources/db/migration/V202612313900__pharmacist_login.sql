-- A pharmacist can be linked to the login they use (CMP-04). A counter bill they make then records them as the pharmacist who
-- dispensed it (sales_invoice.pharmacist_*, already a snapshot), and their own name is chosen first on an invoice.
alter table pharmacist add column user_id uuid references app_user (id);
create unique index ux_pharmacist_tenant_user on pharmacist (tenant_id, user_id) where user_id is not null;
