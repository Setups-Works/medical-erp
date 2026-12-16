-- Permissions of the Bundles / kits page (CAT-26, ADR-0014). Role grants are the builder's choice, Prakalya to confirm
-- (PAGES.md: OW IM): catalog.bundle.view and catalog.bundle.manage for OWNER and INVENTORY_MANAGER.
insert into permission (code, description) values
    ('catalog.bundle.view', 'See bundles / kits made of component medicines'),
    ('catalog.bundle.manage', 'Add, change and deactivate bundles / kits');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.bundle.view'),
    ('INVENTORY_MANAGER', 'catalog.bundle.view'),
    ('OWNER', 'catalog.bundle.manage'),
    ('INVENTORY_MANAGER', 'catalog.bundle.manage');
