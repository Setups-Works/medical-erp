# Backend module catalogue

Implementation detail per module (endpoints, rules, error codes, events, tests): [BACKEND_IMPLEMENTATION.md](BACKEND_IMPLEMENTATION.md) §6.

Package root: `com.setupsworks.marunthagam.modules.<module>`. Each module has `api / web / service / domain / repository / mapper`. Only `api` is visible to other modules.

Base-plan names are kept as **sub-domains** inside fewer, larger modules so beginners have fewer boundaries to manage.

| Module | Owns (tables, roughly) | Base-plan names merged in | Public API (examples) | Publishes events | Allowed deps | Phase |
|---|---|---|---|---|---|---|
| `auth` | refresh_token, login_attempt, password_reset, device | auth | `AuthFacade.currentUser()`; built: login, refresh, logout, sign-up, verify, forgot / reset password | `UserLoggedIn` | identity, notification (reset email) | 1 |
| `tenancy` | tenant, state, company, licence, branch, financial_year, number_series, tenant_setting, onboarding_progress (+ seeded lookup_option, setting_definition, onboarding_step) | company, branch | `TenantFacade`, `GoLiveCheck` SPI, `BranchDirectory`, `SettingsFacade`, `LookupLists` (`TenantContext` lives in shared `security`), `BranchFacade` later | `TenantWentLive`, `BranchCreated` | — | 1 |
| `identity` | app_user, user_role, user_branch, role, permission, permission_module, role_permission, role_override, invitation, invitation_branch, consent, verification | users, roles | `SignupFacade`, `EmailVerification`, `MobileVerification`, `CredentialCheck`, `LoginAccount`, `PasswordAccounts`, `InvitationAcceptance` (`PermissionChecker` lives in shared `security`) | — (later `UserInvited`, `RoleChanged`) | tenancy, notification (EmailSender / SmsSender for one-time links), audit | 1 |
| `subscription` | plan, license, license_event, license_activation_attempt, usage (LICENSING.md) | subscription, licensing | `EntitlementGuard.requireEdition/Feature/Capacity/Writable`, `EditionGuard.require(WHOLESALE)` | `LicenseActivated`, `LicenseChanged`, `PlanChanged` | tenancy | 5 |
| `platform` | platform_user, platform_permission, reference_dataset(+_load), ref_pincode, ref_ifsc, onboarding_case, onboarding_nudge(+_template) | — (new, ADR-0020) | `ReferenceLookup.pincode/ifsc`; built: staff login, `/api/v1/platform/reference-data`, `/api/v1/reference/*` | — | integrations, notification | 2 |
| `audit` | audit_log (monthly partitions kept ahead by `AuditPartitionJob`) | audit | `AuditRecorder`, `AuditPeople` SPI | — | — | 1 |
| `notification` | notification, template, channel_config | notifications | `Notifier.send(...)` | — | tenancy | 4 |
| `files` | stored_file | — | `FileStore.put/get` (built; signed URLs come with object storage), `FileKind`; content sniffing (CSV / XLSX) | — | audit | 2 |
| `imports` | import_job, import_row | — (new, PLT-16 / ADM-06) | `ImportHandler` SPI (one bean per import type, implemented by the module that owns the data: `items` in `catalog`); built: `/api/v1/imports` (upload → dry run → review → approve → commit, error file, re-run, discard) | — | files, audit | 3 |
| `sync` | device_registration, sync_batch, sync_conflict | — | `/api/v1/sync/*` | `OfflineInvoiceAccepted` | sales, inventory, catalog, party | 5 |
| `catalog` | item (medicine), manufacturer, salt/composition, category, unit, hsn, barcode, rack_location, substitute | medicine, categories | `CatalogFacade.findItem` | `ItemChanged` | audit, tenancy, imports (the `items` import handler), taxation | 2 |
| `party` | party (supplier/customer/retailer), party_gst, party_contact, credit_terms | suppliers, customers | `PartyFacade.creditStatus`; built: `/api/v1/gstin-verifications/{gstin}` | `PartyChanged` | tenancy, integrations | 2 |
| `pricing` | price_list, price_list_item, scheme, discount_rule, offer, offer_target, offer_use | pricing | `PricingEngine.price(lines)`, `Offers`; SPI `CustomerSegments` (implemented by `crm`) | — | catalog, party | 3 |
| `purchase` | purchase_order, purchase_invoice(+lines), grn, import_job, supplier_offer_list, supplier_offer | purchase | `PurchaseFacade` | `PurchasePosted` | catalog, party, pricing, taxation, inventory, files | 3 |
| `inventory` | batch, batch_category, inventory_movement, stock_balance, stock_transfer, stock_adjustment, stock_count | inventory | `StockFacade.consume/receive/available` | `StockLow`, `BatchExpiring` | catalog, tenancy | 3 |
| `sales` | sales_order, sales_invoice(+lines), held_bill, gift_voucher(+entries), delivery | sales, billing | `SalesFacade` | `InvoicePosted`, `InvoiceCancelled`, `GiftVoucherPosted` | catalog, party, pricing, taxation, inventory, compliance | 4 |
| `returns` | sales_return, purchase_return, expiry_return, credit_note, debit_note | returns | `ReturnsFacade` | `ReturnPosted` | sales, purchase, inventory, taxation | 4 |
| `compliance` | schedule_register_entry, prescription, doctor, pharmacist, banned_drug | — (new) | `ComplianceGuard.checkSale` | — | catalog, files, tenancy, audit | 4 |
| `payment` | payment, receipt, allocation, payment_mode | payments | `PaymentFacade` | `PaymentRecorded` | party | 4 |
| `accounting` | ledger_account, voucher, voucher_entry, expense, day_close, advance_tax_plan, advance_tax_payment | accounting | `LedgerFacade.balance` | — | approval, audit, imports, notification, party, payment, purchase, returns, sales, taxation, tenancy | 5 |
| `taxation` | tax_rate, hsn_tax, einvoice_request, gstr_export | taxation | `EInvoiceService` (the GST maths is `common.gst.GstCalculator`) | — | catalog, party, purchase (read-only, invoice validation GST-11) | 3 |
| `reporting` | read models / SQL views only | reports | `/api/v1/reports/*` | — | everything (read-only) | 3+ |
| `assistant` | ai_setting, ai_conversation, ai_message, ai_usage_daily, ai_document(+chunk, pgvector) | — (new, P7) | `/api/v1/assistant/*`, `AssistantTool` registry (AI_ASSISTANT.md) | — | tenancy, identity, audit, subscription, integrations, files, and the `api` packages of sales, inventory, pricing, catalog, reporting (read-only) | 7 |
| `trade` | trade_connection, trade_item_map, trade_order(+line), portal_access, portal_session | — (new, MKT-03) | — | — | audit, catalog, identity, party, payment, purchase, sales, tenancy | 6 |
| `fieldsales` | salesman_login, field_visit (routes and the salesman master belong to sales) | — (new, MOB-02) | — | — | audit, catalog, identity, party, sales, tenancy | 6 |
| `developer` | api_client, api_client_usage, api_client_request, api_scope, api_scope_endpoint, webhook_event_type, webhook_endpoint, webhook_delivery | — (new, ADM-12, ADR-0026) | — | SalePosted, SalesOrderAnswered, PurchasePosted, PurchaseReversed, CustomerReceiptRecorded, CustomerReceiptReversed | audit, sales, purchase, payment | 7 |

## Rules

1. `@ApplicationModule(allowedDependencies = …)` in each module's `package-info.java` must match the "Allowed deps" column. Changing it is an architectural decision → ADR + tech lead review.
2. Cross-module writes inside one business transaction (e.g. sales → inventory) are **synchronous facade calls** in the same transaction. Side effects (ledger posting, notifications) are **events**.
3. Accounting listens to events and posts vouchers. If the listener fails, the event stays in the publication registry and is retried; reconciliation report flags gaps.
4. `reporting` never writes. Heavy reports read from SQL views/materialized views under `db/migration`.

## Adding a new module (checklist)

1. Create `modules/<name>/{api,web,service,domain,repository,mapper}` + `package-info.java`.
2. Add a row to the table above and to [ARCHITECTURE.md](ARCHITECTURE.md) §4 diagram.
3. Add `modules/<name>/AGENTS.md` from the template in `backend/marunthagam-api/AGENTS.md`.
4. Migrations, RLS, permissions (`<module>.<resource>.<action>`), audit, tests incl. cross-tenant.
