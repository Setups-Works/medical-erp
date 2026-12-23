# crm module
Loyalty, segments, memberships and the CRM dashboard. Reads party and sales tables by SQL; depends only on `audit::api`, `sales::api`, `notification::api`.
- `GET/PUT /api/v1/crm/loyalty-program` (PTY-08). Off by default. Points are not yet taken off a bill at the counter and membership discounts are not applied in billing.
