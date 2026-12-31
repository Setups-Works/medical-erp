# App navigation (sidebar)

The Marunthagam web and desktop apps use **one sidebar**: Dashboard, then 10 groups (Sales, Purchase, Inventory, Masters, Wholesale, Finance, CRM & Engagement, Reports, GST & Compliance, Administration). The desktop app adds a **menu bar** built from the same table (below). **Masters** has three sections: Inventory masters (product), Party masters (customer, vendor) and Accounts masters (ledger groups, ledgers); the full list of masters is in [MASTERS.md](../product/MASTERS.md). Every route here must exist in [PAGES.md](../product/PAGES.md); `scripts/docs/build_pages.py` fails if not. Pages not in the sidebar (details, forms, settings sub-pages) are reached from their list or from Settings Home. This file is the source of truth for the menu. `apps/web/src/config/nav.generated.ts` is generated from it by `pnpm gen:nav` (`scripts/nav/build-nav.mjs`, NAV-01; `pnpm check:nav` and a unit test fail when it is stale), and Marunthagam Hub shows it as the **Product map**.

Rules:
- Items are hidden when the company's edition doesn't include them (W = wholesale only) or the user lacks the permission.
- Routes live under `apps/web/src/app/(app)/`. The feature owner builds the screen (see `docs/team/members/README.md`).
- A menu item is **live** when all its Must feature IDs are Done. In the app, an item links to its screen once `apps/web/src/app/(app)<route>/page.tsx` exists (the generator checks); until then it shows as "Soon" without a link.
- **Permission** is the `module.resource.action` code (ADR-0014) a person needs to see the item; `all` = every signed-in person. Fill it in the PR that ships the screen: the generator refuses a built screen without one. Pages outside the sidebar (e.g. `/admin/roles`) highlight the item in the same area that shares a feature ID in PAGES.md.
- **Section** groups items under a sub-heading inside a group (used by Masters). **Shortcut** is the go-to key from [KEYBOARD_SHORTCUTS.md](KEYBOARD_SHORTCUTS.md); keep both files in step.
- Adding or renaming a menu item = edit this table (Nitheesh approves) + FEATURES.md if it needs a new feature.

| Group | Menu item | Route | Edition | Feature IDs | Section | Shortcut | Permission |
|---|---|---|---|---|---|---|---|
| Dashboard | Home dashboard | /dashboard | B | RPT-01, DSH-01, DSH-08 |  | `G H` | `all` |
| Dashboard | Ask the assistant | /assistant | B | AIA-01 |  |  | `assistant.chat.use` |
| Dashboard | Retail dashboard | /dashboard/retail | R | DSH-02 |  |  | `sales.dashboard.view` |
| Dashboard | Wholesale dashboard | /dashboard/wholesale | W | DSH-03 |  |  | `sales.wholesale.view` |
| Dashboard | Inventory dashboard | /dashboard/inventory | B | DSH-04 |  |  | `inventory.dashboard.view` |
| Dashboard | Financial dashboard | /dashboard/finance | B | DSH-05, ACX-13 |  |  | `finance.reports.view` |
| Dashboard | Income-tax overview | /dashboard/income-tax | B | ACX-10 |  |  | `accounting.incometax.view` |
| Dashboard | Branch dashboard | /dashboard/branches | B | DSH-06, MKT-10, RPT-10 |  |  | `reporting.branch.view` |
| Dashboard | Owner Overview | /dashboard/owner | B | MOB-01 |  |  | `approval.request.decide` |
| Dashboard | Activity timeline | /activity | B | DSH-07 |  |  | `audit.activity.view` |
| Sales | POS Billing | /sales/pos | R | POS-01, POS-02, POS-03, POS-07, POS-09, POS-10, POS-15 |  | `G P` | `compliance.prescription.link` |
| Sales | Quick Bill | /sales/quick-bill | R | MOB-06 |  |  | `sales.bill.create` |
| Sales | Sales Invoices | /sales/invoices | B | WHS-03, POS-10, GST-02 |  | `G I` | `sales.invoice.view` |
| Sales | Dosage Labels | /sales/labels | B | INV-21 |  |  | `sales.invoice.print` |
| Sales | Sales Orders | /sales/orders | W | WHS-01, WHS-02, DOC-01 |  | `G O` | `sales.order.view` |
| Sales | Online Orders | /orders/online | R | OMN-02, OMN-03, OMN-04, INT-06 |  |  | `online.order.view` |
| Sales | Cash Register | /sales/cash-register | R | POS-14 |  |  | `sales.shift.view` |
| Sales | Home Delivery | /delivery | R | DLV-01, POS-18 |  |  | `sales.delivery.view` |
| Sales | Fleet and riders | /delivery/fleet | B | DLV-03 |  |  | `sales.fleet.view` |
| Sales | Counter Closing | /sales/counter-closing | R | POS-14 |  |  | `sales.shift.view` |
| Sales | Quotations | /sales/quotations | B | POS-19, DOC-01 |  |  | `sales.quotation.view` |
| Sales | Delivery Challans | /sales/challans | W | DOC-01, WHS-05 |  |  | `sales.challan.view` |
| Sales | Discount Approvals | /sales/approvals | B | POS-21, PLT-19 |  |  | `approval.request.view` |
| Sales | Sales Returns | /sales/returns | B | RET-01, POS-12 |  | `G E` | `returns.sales.view` |
| Sales | Credit Notes | /sales/credit-notes | B | RET-02 |  |  | `returns.creditnote.view` |
| Purchase | Purchase Orders | /purchase/orders | B | PUR-01, PUR-11, MKT-01 |  | `G Q` | `purchase.order.view` |
| Purchase | Indents | /purchase/indents | B | PUR-20 |  |  | `purchase.indent.view` |
| Purchase | Purchase Invoices | /purchase/invoices | B | PUR-02, PUR-05, PUR-07, PUR-08 |  | `G U` | `purchase.invoice.view` |
| Purchase | Goods Received | /purchase/grn | B | PUR-03, DOC-02 |  | `G N` | `purchase.grn.view` |
| Purchase | Purchase Returns | /purchase/returns | B | RET-03 |  |  | `returns.purchase.view` |
| Purchase | Supplier Claims | /purchase/claims | B | RET-04 |  |  | `returns.claim.view` |
| Purchase | Debit Notes | /purchase/debit-notes | B | RET-03 |  |  | `returns.debitnote.view` |
| Purchase | Purchase Import | /purchase/import | B | PUR-04 |  |  | `all` |
| Purchase | Purchase Inbox | /purchase/inbox | B | PUR-21 |  |  | `purchase.inbox.manage` |
| Purchase | Pending Purchases | /purchase/pending | B | PUR-13 |  |  | `all` |
| Purchase | Purchase Verification | /purchase/verification | B | PUR-14 |  |  | `all` |
| Purchase | Distributor Marketplace | /purchase/marketplace | B | PUR-18 |  |  | `purchase.order.manage` |
| Purchase | Price Analysis | /purchase/price-analysis | B | PUR-09, PUR-15 |  |  | `purchase.supplierprice.view` |
| Inventory | Stock Overview | /inventory/stock | B | RPT-04, INV-10, ANX-02 |  | `G K` | `inventory.stock.view` |
| Inventory | Stock Movements | /inventory/movements | B | INV-02, RPT-04 |  |  | `inventory.stock.view` |
| Inventory | Batch Management | /inventory/batches | B | INV-01, INV-03 |  |  | `inventory.stock.view` |
| Inventory | Batch Recalls | /inventory/recalls | B | INV-20, RPT-14 |  |  | `inventory.stock.view` |
| Inventory | Stock Vouchers | /inventory/stock-vouchers | B | IJX-01 |  |  | `inventory.voucher.view` |
| Inventory | Stock Journal | /inventory/stock-journal | B | IJX-02 |  |  | `inventory.journal.view` |
| Inventory | Stock Reallocation | /inventory/reallocation | B | INV-22 |  |  | `inventory.reallocation.view` |
| Inventory | Stock Transfers | /inventory/transfers | B | INV-08 |  |  | `inventory.transfer.view` |
| Inventory | Stock Adjustments | /inventory/adjustments | B | INV-07, MKT-04 |  |  | `inventory.adjustment.view` |
| Inventory | Expiry Management | /inventory/expiry | B | INV-04, INV-05, RPT-05 |  | `G X` | `inventory.stock.view` |
| Inventory | Rack Management | /inventory/racks | B | CAT-07 |  |  | `catalog.rack.view` |
| Inventory | Low Stock | /inventory/low-stock | B | INV-06 |  |  | `inventory.lowstock.view` |
| Inventory | Stock Valuation | /inventory/valuation | B | INV-10 |  |  | `inventory.valuation.view` |
| Inventory | Stock Reconciliation | /inventory/reconciliation | B | INV-12 |  |  | `inventory.reconciliation.view` |
| Inventory | Reorder Management | /inventory/reorder | B | CAT-08, PUR-11, MKT-01 |  |  | `purchase.reorder.view` |
| Inventory | Stock Reservation | /inventory/reservations | B | INV-17 |  |  | `inventory.reservation.view` |
| Inventory | Stock Aging | /inventory/aging | B | INV-16 |  |  | `inventory.aging.view` |
| Inventory | Fast-moving Stock | /inventory/fast-moving | B | ANX-02 |  |  | `inventory.fastmoving.view` |
| Inventory | Non-moving Stock | /inventory/non-moving | B | INV-13 |  |  | `inventory.nonmoving.view` |
| Inventory | Stock Audit | /inventory/audit | B | INV-09, INV-12 |  |  | `inventory.count.view` |
| Masters | Medicine Master | /masters/items | B | CAT-01, CAT-03, CAT-04, CAT-05, CAT-09 | Inventory masters | `G M` | `catalog.item.view` |
| Masters | Add from a Bill | /masters/items/ai-onboard | B | MKT-09 | Inventory masters |  | `assistant.items.propose` |
| Masters | Generic / Salt | /masters/salts | B | CAT-15 | Inventory masters |  | `catalog.item.view` |
| Masters | Brands | /masters/brands | B | CAT-16 | Inventory masters |  | `catalog.item.manage` |
| Masters | Manufacturers | /masters/manufacturers | B | CAT-16 | Inventory masters |  | `catalog.item.manage` |
| Masters | Categories | /masters/categories | B | CAT-06 | Inventory masters |  | `catalog.item.manage` |
| Masters | Drug Schedules | /masters/schedules | B | CAT-03 | Inventory masters |  | `catalog.schedule.manage` |
| Masters | Units & Taxes | /masters/units | B | CAT-17, CAT-02, GST-01 | Inventory masters |  | `catalog.item.manage` |
| Masters | Suppliers | /masters/suppliers | B | PTY-01 | Party masters | `G V` | `party.supplier.view` |
| Masters | Customers | /masters/customers | B | PTY-02, PTY-03 | Party masters | `G C` | `party.customer.view` |
| Masters | Registration Links | /masters/parties/invite | B | PTY-33 | Party masters |  | `party.registration.view` |
| Masters | Customer Groups | /masters/customer-groups | B | PTY-12 | Party masters |  | `party.group.view` |
| Masters | Doctors | /masters/doctors | R | PTY-05 | Party masters | `G D` | `compliance.doctor.view` |
| Masters | Salesmen | /masters/salesmen | W | DOC-04, WHS-09 | Party masters |  | `sales.master.view` |
| Masters | Agents | /masters/agents | W | PTY-28 | Party masters |  | `sales.master.view` |
| Masters | Ledger Groups | /finance/account-groups | B | ACX-14 | Accounts masters | `G A` | `accounting.books.view` |
| Masters | Ledgers | /finance/accounts | B | ACC-03, ACX-03, ACX-15, ACX-16 | Accounts masters | `G L` | `accounting.books.view` |
| Masters | Posting Rules | /finance/posting-rules | B | ACX-17 | Accounts masters |  | `accounting.posting.view` |
| Masters | TDS / TCS Sections | /finance/tds-sections | B | ACX-06 | Accounts masters |  | `accounting.books.view` |
| Wholesale | Distributor Orders | /wholesale/distributor-orders | B | MKT-03 |  |  | `purchase.order.view` |
| Wholesale | Order Processing | /wholesale/orders/processing | W | WHS-02 |  |  | `sales.order.view` |
| Wholesale | Retailer Orders | /wholesale/retailer-orders | W | WHS-01, WHS-10 |  |  | `sales.order.view` |
| Wholesale | Scheme Claims | /wholesale/scheme-claims | W | WHS-14 |  |  | `returns.claim.view` |
| Wholesale | Delivery Planning | /wholesale/delivery-planning | W | WHS-12 |  |  | `sales.challan.view` |
| Wholesale | Routes | /wholesale/routes | W | WHS-11 |  |  | `sales.challan.view` |
| Wholesale | Wholesale Invoices | /wholesale/invoices | W | WHS-03, WHS-06, WHS-15, WHS-16, DOC-06 |  |  | `sales.invoice.view` |
| Wholesale | Bulk Billing | /wholesale/billing | W | WHS-03, WHS-06, WHS-07 |  | `G W` | `sales.invoice.create` |
| Wholesale | Distributor Pricing | /wholesale/pricing | W | PRC-02, PRC-03, PRC-11 |  |  | `pricing.rule.view` |
| Wholesale | Price Lists | /wholesale/price-lists | W | PRC-02, PRC-03 |  |  | `pricing.pricelist.view` |
| Wholesale | Schemes & Offers | /wholesale/schemes | B | PRC-04, PRC-05, PRC-10, WHS-08 |  |  | `pricing.scheme.view` |
| Wholesale | Credit Limits | /wholesale/credit | W | PTY-07, WHS-04 |  |  | `party.outstanding.view` |
| Wholesale | Customer Claims | /wholesale/claims | W | WHS-13 |  |  | `returns.customerclaim.view` |
| Wholesale | Delivery Management | /wholesale/delivery | W | WHS-05 |  |  | `sales.challan.view` |
| Wholesale | Dispatch | /wholesale/dispatch | W | WHS-05, WHS-20 |  |  | `sales.challan.view` |
| Wholesale | Salesman Orders | /wholesale/salesman-orders | W | MOB-02 |  |  | `fieldsales.visit.manage` |
| Wholesale | Collect Payments | /wholesale/collect | W | MOB-03 |  |  | `payment.collection.record` |
| Wholesale | Sales Targets | /wholesale/targets | W | WHS-22 |  |  | `sales.target.view` |
| Wholesale | Sub-stockists | /wholesale/sub-stockists | W | WHS-18 |  |  | `sales.substockist.view` |
| Finance | Cash & Bank | /finance/cash-book | B | ACC-06, ACX-08 |  | `G B` | `accounting.books.view` |
| Finance | Day Book | /finance/day-book | B | ACC-06 |  |  | `accounting.books.view` |
| Finance | Bank Book | /finance/bank-book | B | ACC-06, ACX-08 |  |  | `accounting.books.view` |
| Finance | Receipts | /finance/receipts | B | ACC-01, ACC-14 |  |  | `payment.customer.view` |
| Finance | Online Payments | /finance/online-payments | B | POS-08 |  |  | `payment.online.view` |
| Finance | Cheques | /finance/cheques | B | ACC-16 |  |  | `payment.cheque.view` |
| Finance | Period Lock | /finance/period-lock | B | PLT-23 |  |  | `tenancy.periodlock.view` |
| Finance | Year Closing | /finance/year-closing | B | PLT-04 |  |  | `accounting.yearclose.view` |
| Finance | Rate-difference Notes | /finance/notes | B | ACC-15 |  |  | `returns.ratenote.view` |
| Finance | Payments | /finance/payments | B | ACC-02 |  |  | `payment.supplier.view` |
| Finance | Expenses | /finance/expenses | B | ACC-05, ACX-02 |  |  | `accounting.books.view` |
| Finance | General Ledger | /finance/ledger | B | ACX-13, ACC-06, PTY-06 |  |  | `accounting.books.view` |
| Finance | Trial Balance | /finance/trial-balance | B | ACX-07, ACC-08 |  |  | `accounting.books.view` |
| Finance | Journal Entries | /finance/journal | B | ACX-01 |  | `G J` | `accounting.journal.view` |
| Finance | Contra Entries | /finance/contra | B | ACX-01 |  |  | `accounting.journal.view` |
| Finance | Fixed Assets | /finance/assets | B | ACX-04 |  |  | `accounting.books.view` |
| Finance | Loans | /finance/loans | B | ACX-05 |  |  | `accounting.books.view` |
| Finance | Bank Reconciliation | /finance/bank-reconciliation | B | ACC-07 |  |  | `accounting.books.view` |
| Finance | Cash-flow Forecast | /finance/cash-forecast | B | ACX-18 |  |  | `accounting.books.view` |
| Finance | Financial Statements | /finance/statements | B | ACC-08, ACX-07 |  |  | `accounting.books.view` |
| Finance | Profit & Loss | /finance/profit-and-loss | B | ACX-07, ACC-08 |  |  | `accounting.books.view` |
| Finance | Balance Sheet | /finance/balance-sheet | B | ACX-07, ACC-08 |  |  | `accounting.books.view` |
| Finance | Cash Flow | /finance/cash-flow | B | ACX-12 |  |  | `reporting.cashflow.view` |
| CRM & Engagement | Prescription Records | /compliance/prescriptions | R | CMP-03, SEC-17 |  |  | `compliance.prescription.view` |
| CRM & Engagement | CRM Dashboard | /crm | B | CRM-03 |  |  | `crm.dashboard.view` |
| CRM & Engagement | Customer History | /crm/customers | B | CRM-01 |  |  | `party.customer.view` |
| CRM & Engagement | Stock Requests | /crm/stock-requests | R | CRM-11 |  |  | `crm.stockrequest.view` |
| CRM & Engagement | Reminders | /crm/reminders | B | PTY-09, CRM-06 |  |  | `crm.reminder.view` |
| CRM & Engagement | Loyalty | /crm/loyalty | R | PTY-08 |  |  | `crm.loyalty.view` |
| CRM & Engagement | Greetings | /crm/greetings | B | CRM-12 |  |  | `crm.greeting.manage` |
| CRM & Engagement | Memberships | /crm/memberships | R | CRM-08 |  |  | `crm.membership.view` |
| CRM & Engagement | Segments | /crm/segments | B | CRM-10 |  |  | `crm.segment.view` |
| CRM & Engagement | Offers & Coupons | /crm/offers | R | CRM-05, PRC-15 |  |  | `pricing.offer.view` |
| CRM & Engagement | Gift Vouchers | /crm/vouchers | R | CRM-09 |  |  | `sales.voucher.view` |
| CRM & Engagement | Feedback | /crm/feedback | B | ENG-02 |  |  | `crm.feedback.view` |
| CRM & Engagement | Support Tickets | /crm/tickets | B | CRM-07 |  |  | `crm.ticket.view` |
| CRM & Engagement | Complaints | /crm/complaints | B | CRM-02 |  |  | `crm.complaint.view` |
| CRM & Engagement | Notifications | /notifications | B | NTF-01, NTF-05, ENG-01 |  |  | `all` |
| Reports | Reports Centre | /reports | B | RPT-13, RPT-16 |  | `G R` | `all` |
| Reports | Sales Reports | /reports/sales | B | RPT-02, ANX-03, ANX-06 |  |  | `reporting.salesregister.view` |
| Reports | Customer-wise Sales | /reports/sales/customers | B | RPT-02, ANX-03 |  |  | `reporting.salesregister.view` |
| Reports | Sales Performance | /reports/sales-performance | B | ANX-03, WHS-09 |  |  | `reporting.salesregister.view` |
| Reports | Manufacturer-wise Reports | /reports/manufacturers | B | RPT-20 |  |  | `reporting.manufacturer.view` |
| Reports | Staff Performance | /reports/staff-performance | B | ANX-08 |  |  | `reporting.staff.view` |
| Reports | Cash Flow | /reports/cash-flow | B | ACX-12 |  |  | `reporting.cashflow.view` |
| Reports | Commission & TDS | /reports/commissions | B | RPT-21 |  |  | `reporting.commission.view` |
| Reports | Customer Retention | /reports/retention | B | ANX-09 |  |  | `reporting.retention.view` |
| Reports | Customer & Product Intelligence | /reports/intelligence | B | ANX-04, ANX-10 |  |  | `reporting.intelligence.view` |
| Reports | Fraud Alerts | /reports/fraud-alerts | B | SEC-05 |  |  | `reporting.fraud.view` |
| Reports | Salesman Report | /reports/salesmen | W | WHS-09 |  |  | `reporting.salesman.view` |
| Reports | Outstanding Report | /reports/outstanding | B | RPT-07, RPT-17 |  |  | `party.outstanding.view` |
| Reports | Purchase Reports | /reports/purchase | B | RPT-03 |  |  | `reporting.purchase.view` |
| Reports | Stock Reports | /reports/stock | B | RPT-04, INV-13 |  |  | `inventory.stock.view` |
| Reports | Stock Aging Report | /reports/stock-aging | B | INV-16 |  |  | `inventory.aging.view` |
| Reports | Dead Stock Report | /reports/dead-stock | B | INV-13 |  |  | `inventory.nonmoving.view` |
| Reports | Expiry Reports | /reports/expiry | B | RPT-05 |  |  | `inventory.stock.view` |
| Reports | Profit Reports | /reports/profit | B | RPT-06, ANX-01 |  |  | `reporting.profit.view` |
| Reports | GST Reports | /reports/gst | B | GST-03, GST-04, GST-05, RPT-08 |  |  | `reporting.gst.view` |
| Reports | Financial Reports | /reports/financial | B | ACX-07, RPT-07 |  |  | `accounting.books.view` |
| Reports | Exception Report | /reports/exceptions | B | RPT-18 |  |  | `reporting.exceptions.view` |
| Reports | Group Register | /reports/groups | B | RPT-22 |  |  | `reporting.groups.view` |
| Reports | Payment Behaviour | /reports/payment-behaviour | B | RPT-19 |  |  | `reporting.paybehaviour.view` |
| Reports | Reorder Report | /reports/reorder | B | PUR-11 |  |  | `purchase.reorder.view` |
| Reports | Branch Comparison | /reports/branches | B | RPT-10 |  |  | `reporting.branch.view` |
| Reports | Audit Report | /reports/audit | B | PLT-12 |  |  | `audit.log.view` |
| GST & Compliance | GST Summary | /gst | B | ACX-09, RPT-08 |  | `G T` | `taxation.report.view` |
| GST & Compliance | GSTR-1 Preparation | /gst/gstr-1 | B | GST-03 |  |  | `taxation.report.view` |
| GST & Compliance | GSTR-3B Preparation | /gst/gstr-3b | B | GST-04 |  |  | `taxation.report.view` |
| GST & Compliance | Input Tax Credit | /gst/itc | B | GST-10 |  |  | `taxation.report.view` |
| GST & Compliance | GST Reconciliation | /gst/reconciliation | B | GST-05 |  |  | `taxation.report.view` |
| GST & Compliance | Invoice Management | /gst/ims | B | GST-14 |  |  | `taxation.report.view` |
| GST & Compliance | Reverse Charge | /gst/rcm | B | GST-12 |  |  | `taxation.report.view` |
| GST & Compliance | GSTR-9 Summary | /gst/gstr-9 | B | GST-13 |  |  | `taxation.report.view` |
| GST & Compliance | Composition Returns | /gst/composition | B | GST-07 |  |  | `taxation.report.view` |
| GST & Compliance | E-invoice & E-way Bill | /gst/e-invoices | W | WHS-06, WHS-07, GST-06 |  |  | `sales.invoice.view` |
| GST & Compliance | Statutory Registers | /compliance/registers | R | CMP-01, CMP-02, CMP-10 |  | `G Z` | `compliance.register.view` |
| GST & Compliance | Schedule X Records | /compliance/registers/x | R | CMP-02 |  |  | `compliance.register.view` |
| GST & Compliance | Controlled Stock Register | /compliance/controlled-stock | R | CMP-10 |  |  | `compliance.register.view` |
| GST & Compliance | Regulatory Audit | /compliance/audit | B | CMP-11 |  |  | `compliance.audit.view` |
| GST & Compliance | Restricted Alerts | /compliance/alerts | R | CMP-09 |  |  | `compliance.alerts.view` |
| GST & Compliance | Destruction Register | /compliance/destruction | R | CMP-14 |  |  | `compliance.destruction.view` |
| GST & Compliance | Drug Licences | /compliance/licences | B | CMP-05, PTY-04 |  |  | `compliance.licence.view` |
| GST & Compliance | GST Configuration | /gst/settings | B | GST-09 |  |  | `taxation.settings.manage` |
| Administration | Settings Home | /admin | B | PLT-13 |  | `G ,` | `all` |
| Administration | Company Settings | /admin/company | B | PLT-01, PLT-02, PLT-13 |  |  | `tenancy.company.view` |
| Administration | Firms | /admin/firms | B | PLT-02, POS-29 |  |  | `tenancy.firm.view` |
| Administration | Branches & Warehouses | /admin/branches | B | PLT-03, MKT-06 |  |  | `tenancy.branch.view` |
| Administration | Number Series | /admin/number-series | B | PLT-05 |  |  | `tenancy.numbering.manage` |
| Administration | Users & Roles | /admin/users | B | PLT-06, PLT-07 |  |  | `identity.user.view` |
| Administration | Devices | /admin/devices | B | PLT-11, DSK-05 |  |  | `sync.device.view` |
| Administration | Import Centre | /admin/imports | B | PLT-16, ADM-06 |  |  | `imports.job.view` |
| Administration | Clone Set-up | /admin/clone | B | PLT-31 |  |  | `tenancy.clone.view` |
| Administration | Custom Fields | /admin/custom-fields | B | PLT-30 |  |  | `customfield.field.view` |
| Administration | Head-office Control | /admin/central-control | B | PLT-29 |  |  | `central.control.view` |
| Administration | Data & Residency | /admin/data | B | PLT-37 |  |  | `data.exit.view` |
| Administration | Assistant settings | /admin/assistant | B | AIA-08, AIA-10, AIA-11 |  |  | `assistant.settings.manage` |
| Administration | Assistant documents | /admin/assistant/documents | B | AIA-12 |  |  | `assistant.documents.manage` |
| Administration | Hospital pharmacy | /admin/integrations/hospital | B | INT-09, INT-13, INT-14 |  |  | `hospital.ip.view` |
| Administration | Received prescriptions | /admin/integrations/prescriptions | B | INT-07, INT-08 |  |  | `hospital.rx.view` |
| Administration | Single sign-on | /admin/sso | B | PLT-33, PLT-34 |  |  | `security.sso.manage` |
| Administration | Security Policies | /admin/security | B | PLT-35, PLT-36 |  |  | `security.policy.view` |
| Administration | Security Centre | /admin/security-center | B | SEC-12, SEC-13 |  |  | `security.centre.view` |
| Administration | Owner Digest | /admin/notifications/digest | B | NTF-07 |  |  | `reporting.digest.view` |
| Administration | WhatsApp Usage | /admin/integrations/whatsapp/usage | B | NTF-08 |  |  | `notification.whatsapp.view` |
| Administration | WhatsApp | /admin/integrations/whatsapp | B | ENG-01, NTF-03 |  |  | `crm.campaign.manage` |
| Administration | Accounting Export | /admin/integrations/accounting | B | ACC-10, INT-03, INT-15 |  |  | `accounting.integration.export` |
| Administration | Print Designer | /admin/printing/designer | B | DOC-05 |  |  | `sales.printdesign.view` |
| Administration | Accountant Access | /admin/accountant-access | B | PLT-27 |  |  | `identity.accountant.view` |
| Administration | Export Centre | /admin/exports | B | RPT-11, ADM-07, SEC-11 |  |  | `reporting.export.view` |
| Administration | Data Migration | /admin/migration | B | PLT-26 |  |  | `imports.job.view` |
| Administration | Approval Workflows | /admin/approvals | B | PLT-19 |  |  | `approval.request.view` |
| Administration | Audit Logs | /admin/audit | B | PLT-12 |  |  | `audit.log.view` |
| Administration | Login History | /admin/login-history | B | ADM-05 |  |  | `audit.log.view` |
| Administration | Data Health | /admin/data-health | B | ADM-14 |  |  | `audit.datahealth.view` |
| Administration | Sandbox | /admin/sandbox | B | PLT-38 |  |  | `tenancy.sandbox.manage` |
| Administration | Branding | /admin/branding | B | ADM-20 |  |  | `tenancy.branding.manage` |
| Administration | Backups | /admin/backups | B | ADM-08 |  |  | `data.exit.manage` |
| Administration | Help & Support | /help | B | ADM-11, ADM-17 |  |  | `tenancy.support.use` |
| Administration | Staff Training | /help/training | B | ADM-13 |  |  | `all` |
| Administration | API Keys | /admin/api-keys | B | ADM-12, INT-05 |  |  | `developer.key.view` |
| Administration | Webhooks | /admin/webhooks | B | ADM-12, INT-05 |  |  | `developer.webhook.view` |
| Administration | Developer Portal | /developers | B | INT-16, ADM-12 |  |  | `developer.key.view` |
| Administration | Data Retention | /admin/retention | B | ADM-09, CMP-07 |  |  | `compliance.retention.view` |
| Administration | Billing & Invoices | /admin/billing | B | ADM-10 |  |  | `subscription.billing.view` |
| Administration | Integrations | /admin/integrations | B | ADM-01 |  |  | `notification.whatsapp.manage` |
| Administration | SMS Integration | /admin/integrations/sms | B | NTF-04 |  |  | `notification.sms.view` |
| Administration | Subscriptions | /admin/subscription | B | PLT-14 |  |  | `subscription.plan.view` |
| Administration | License | /admin/license | B | LIC-09 |  |  | `subscription.license.view` |
| Administration | Tenant Health | /admin/health | B | PLT-40 |  |  | `tenancy.health.view` |

Sidebar look: see DESIGN_LANGUAGE §5 (56 px icon rail expanding to a 256 px panel; groups 13.5 px sentence case; items 13 px on a hairline guide; active item raised with a ring, 500 weight and an accent marker). One lucide icon per group: Dashboard `LayoutDashboard`, Sales `Receipt`, Purchase `ShoppingCart`, Inventory `Boxes`, Masters `Database`, Wholesale `Truck`, Finance `Landmark`, CRM & Engagement `HeartHandshake`, Reports `BarChart3`, GST & Compliance `ShieldCheck`, Administration `Settings2`. The Dashboard group shows only the dashboards the user's role may see (ROLES_AND_DASHBOARDS.md).


## Platform sidebar (Marunthagam staff, ADR-0020)

The `/platform` pages (Super Admin, ROLES_AND_DASHBOARDS.md "SA") use the same sidebar and top bar as the tenant app, with their own menu below. It is generated into `PLATFORM_ITEMS` by the same `pnpm gen:nav`: an item links once `apps/web/src/app/platform/(staff)<route>/page.tsx` exists, else it shows "Soon". **Permission** is the `platform.*` code a staff member needs (ADR-0020); fill it in the PR that ships the screen. Every route here must be in PAGES.md.

| Group | Menu item | Route | Feature IDs | Permission |
|---|---|---|---|---|
| Overview | Platform dashboard | /platform | DSH-09, PLT-15 | `platform.customer.view` |
| Customers | Onboarding pipeline | /platform/onboarding | PLT-28 | `platform.customer.view` |
| Customers | License console | /platform/licenses | LIC-08, LIC-02, LIC-11 | `platform.license.view` |
| Customers | Plan catalogue | /platform/plans | LIC-01 | `platform.plan.manage` |
| Operations | Reference data | /platform/reference-data | PLT-22 | `platform.reference.view` |
| Operations | Feature flags & releases | /platform/releases | PLT-39 | `platform.release.view` |
| Operations | Reliability | /platform/reliability | PLT-41, PLT-43, SEC-15 | `platform.reliability.view` |
| Operations | Email templates | /platform/email-templates | NTF-09 | `platform.email.manage` |
| Security | Security assurance | /platform/security | PLT-44, SEC-07, SEC-08, SEC-10, SEC-14 | `platform.security.view` |
| Security | Privileged access | /platform/privileged-access | SEC-06 | `platform.privileged.view` |
| Security | Keys & secrets | /platform/keys | SEC-03, SEC-04 | `platform.security.view` |

Platform group icons: Overview `LayoutDashboard`, Customers `Building2`, Operations `Database`, Security `ShieldCheck`.

## Desktop menu bar (NAV-03)

The Electron app shows a native menu bar (Windows: under the title bar, opened with `Alt`; macOS: the system menu). It is **built from the same generated `nav.json` as the sidebar** (edition and permission filters included) plus the app commands below; nobody maintains a second menu by hand. Accelerators come from [KEYBOARD_SHORTCUTS.md](KEYBOARD_SHORTCUTS.md). Owner: Nitheesh (`apps/desktop/src/main/menu.ts`), labels and order reviewed by Meyyarivu.

| Menu | Items |
|---|---|
| **File** | Switch company… · Switch branch… `Ctrl+Alt+B` · Printer profiles… · Save `Ctrl+S` · Export this list… `Ctrl+E` · Print this page… `Ctrl+P` · Save page as PDF… · Export offline backup… (DSK-06) · Lock screen `Ctrl+Alt+L` · Sign out · Exit |
| **Edit** | Undo · Redo · Cut · Copy · Paste · Paste as plain text · Delete · Select all · Find `Ctrl+F` |
| **View** | Command search `Ctrl+K` · Show / hide sidebar `Ctrl+B` · Light / Dark `Ctrl+Alt+T` · Zoom in / out / reset · Full screen `F11` |
| **Go** | Dashboard, then one submenu per sidebar group (Sales, Purchase, Inventory, Masters with its three sections, Wholesale, Finance, CRM & Engagement, Reports, GST & Compliance, Administration), each item showing its `G` shortcut · Back `Alt+←` · Forward `Alt+→` |
| **New** | The `N` create actions: POS bill, sales invoice, sales order, purchase order, purchase invoice, stock transfer, receipt, payment, expense, journal, medicine, customer, supplier, ledger |
| **Vouchers** | The Tally keys: contra `F4`, payment `F5`, receipt `F6`, journal `F7`, sales `F8`, purchase `F9` and the rest of [KEYBOARD_SHORTCUTS.md](KEYBOARD_SHORTCUTS.md) "Tally keys" |
| **Tools** | Sync now `Ctrl+Alt+S` · Sync issues… `Ctrl+Alt+Y` · Held bills · Counter closing · Labels · Devices and printers… · Settings… · My keyboard shortcuts… · My counter PIN… |
| **Window** | New window `Ctrl+Shift+N` · Next window `Ctrl+Tab` · Previous window `Ctrl+Shift+Tab` · Minimise · Zoom and Bring all to front (Mac) · Close window |
| **Help** | Keyboard shortcuts `Ctrl+/` · Help centre `F1` · Training · Check for updates · Show log folder (for support) · About Marunthagam |

Rules: the menu updates when the user switches branch, edition or role; items the user can't open are hidden (not greyed). Wholesale-only items appear only for wholesale-edition companies. The web app has no menu bar; the same commands are in the user menu and command search.
