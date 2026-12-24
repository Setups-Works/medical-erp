-- Offers and coupons at the counter (CRM-05, PRC-15). An offer lowers what is billed as a discount recorded on the invoice; it never gives
-- goods away outside the bill (RESEARCHED_ANSWERS, "Offers and coupons").
create table offer (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    name                  varchar(100)  not null,
    kind                  varchar(10)   not null,
    branch_id             uuid,
    priority              smallint      not null,
    combinable            boolean       not null,
    benefit               varchar(10)   not null,
    benefit_value         numeric(18,4) not null,
    max_discount          numeric(18,4),
    min_bill              numeric(18,4),
    min_qty               integer,
    buy_qty               integer,
    get_qty               integer,
    near_expiry_days      integer,
    valid_from            date          not null,
    valid_to              date,
    -- bit 0 = Monday ... bit 6 = Sunday
    weekdays              smallint      not null default 127,
    from_time             time,
    to_time               time,
    segment_id            uuid          references customer_segment (id),
    spend_days            integer,
    spend_min             numeric(18,4),
    coupon_code           varchar(20),
    max_uses              integer,
    max_uses_per_customer integer,
    is_active             boolean       not null default true,
    created_at            timestamptz   not null,
    created_by            uuid,
    updated_at            timestamptz   not null,
    updated_by            uuid,
    version               bigint        not null default 0,
    constraint uq_offer_id_tenant unique (id, tenant_id),
    constraint fk_offer_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_offer_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_offer_kind check (kind in ('BILL', 'ITEM', 'BUY_GET', 'COMBO')),
    constraint ck_offer_priority check (priority between 1 and 999),
    constraint ck_offer_benefit check (benefit in ('PERCENT', 'AMOUNT') and benefit_value > 0
        and (benefit <> 'PERCENT' or benefit_value <= 100) and (kind <> 'BUY_GET' or benefit = 'PERCENT')),
    constraint ck_offer_amounts check ((max_discount is null or max_discount > 0) and (min_bill is null or min_bill > 0)
        and (min_qty is null or min_qty between 1 and 9999)),
    constraint ck_offer_buy_get check ((kind = 'BUY_GET') = (buy_qty is not null and get_qty is not null)
        and (buy_qty is null) = (get_qty is null)
        and (buy_qty is null or (buy_qty between 1 and 999 and get_qty between 1 and 999))),
    constraint ck_offer_line_rules check ((min_qty is null or kind = 'ITEM')
        and (near_expiry_days is null or (kind in ('ITEM', 'BUY_GET') and near_expiry_days between 1 and 730))),
    constraint ck_offer_dates check (valid_to is null or valid_to >= valid_from),
    constraint ck_offer_weekdays check (weekdays between 1 and 127),
    constraint ck_offer_hours check ((from_time is null) = (to_time is null) and (from_time is null or from_time < to_time)),
    constraint ck_offer_spend check ((spend_days is null) = (spend_min is null)
        and (spend_days is null or (spend_days between 1 and 3650 and spend_min > 0))),
    constraint ck_offer_coupon check (coupon_code is null or coupon_code ~ '^[A-Z0-9-]{3,20}$'),
    constraint ck_offer_uses check ((max_uses is null or max_uses between 1 and 1000000)
        and (max_uses_per_customer is null or max_uses_per_customer between 1 and 1000))
);
create index ix_offer_tenant on offer (tenant_id, is_active, valid_from);
create unique index ux_offer_coupon on offer (tenant_id, coupon_code) where is_active and coupon_code is not null;
alter table offer enable row level security;
create policy tenant_isolation on offer using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- What an offer is for: medicines, categories or manufacturers. None = every medicine. is_reward: what a BUY_GET gives when it isn't more of the same.
create table offer_target (
    id              uuid    primary key,
    tenant_id       uuid    not null references tenant (id),
    offer_id        uuid    not null,
    item_id         uuid    references item (id),
    category_id     uuid    references item_category (id),
    manufacturer_id uuid    references manufacturer (id),
    qty             integer,
    is_reward       boolean not null default false,
    constraint fk_offer_target_offer foreign key (offer_id, tenant_id) references offer (id, tenant_id) on delete cascade,
    constraint ck_offer_target_one check (num_nonnulls(item_id, category_id, manufacturer_id) = 1),
    constraint ck_offer_target_qty check (qty is null or (qty between 1 and 999 and item_id is not null)),
    constraint uq_offer_target unique nulls not distinct (offer_id, item_id, category_id, manufacturer_id, is_reward)
);
create index ix_offer_target_offer on offer_target (tenant_id, offer_id);
alter table offer_target enable row level security;
create policy tenant_isolation on offer_target using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- One row for each offer on each posted bill: the usage report and the limits. Never changed.
create table offer_use (
    id         uuid          primary key,
    tenant_id  uuid          not null references tenant (id),
    branch_id  uuid          not null,
    offer_id   uuid          not null,
    invoice_id uuid          not null,
    party_id   uuid          references party (id),
    used_on    date          not null,
    offer_name varchar(100)  not null,
    discount   numeric(18,4) not null,
    bill_total numeric(18,4) not null,
    created_at timestamptz   not null,
    created_by uuid,
    constraint fk_offer_use_offer foreign key (offer_id, tenant_id) references offer (id, tenant_id),
    constraint fk_offer_use_invoice foreign key (invoice_id, tenant_id, branch_id) references sales_invoice (id, tenant_id, branch_id),
    constraint ck_offer_use_amounts check (discount > 0 and bill_total >= 0),
    constraint uq_offer_use unique (offer_id, invoice_id)
);
create index ix_offer_use_offer on offer_use (tenant_id, offer_id, used_on);
create index ix_offer_use_party on offer_use (tenant_id, offer_id, party_id) where party_id is not null;
alter table offer_use enable row level security;
create policy tenant_isolation on offer_use using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The part of the discount that offers gave; it is included in discount / discount_total.
alter table sales_line add column offer_discount numeric(18,4) not null default 0,
    add constraint ck_sales_line_offer check (offer_discount >= 0 and offer_discount <= discount);
alter table sales_invoice add column offer_discount_total numeric(18,4) not null default 0,
    add constraint ck_sales_invoice_offer check (offer_discount_total >= 0 and offer_discount_total <= discount_total);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('pricing.offers_on_prescription_items', 'BOOLEAN', null, 'false', null, null, 35,
     'Offers also count for prescription medicines', 'Off: a medicine that needs a prescription gets no offer and doesn''t count towards one. Pharmacy councils act against promoting medicines with discounts, so ask yours before turning this on.', 'PRICING', null);

insert into permission (code, description) values
    ('pricing.offer.view', 'See offers and coupons and how much they were used'),
    ('pricing.offer.manage', 'Add, change and switch off offers and coupons');
insert into role_permission (role, permission_code) values
    ('OWNER', 'pricing.offer.view'), ('OWNER', 'pricing.offer.manage'),
    ('BRANCH_MANAGER', 'pricing.offer.view'), ('BRANCH_MANAGER', 'pricing.offer.manage');
