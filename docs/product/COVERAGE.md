# Capability coverage

Checks that Marunthagam covers every capability a pharmacy retail + wholesale ERP must have. Each row lists the feature IDs ([FEATURES.md](FEATURES.md)) that deliver it. Marunthagam Hub shows this table on its **Product map** page, with live progress per capability.

| Capability | Feature IDs | Notes |
|---|---|---|
| Retail billing | POS-01, POS-02, POS-03, POS-07, POS-10, POS-12 | Keyboard-first POS, batch picker, multi-payment, printing |
| Wholesale billing | WHS-01, WHS-02, WHS-03, WHS-04, WHS-06 | Orders → invoice, credit, e-invoice |
| Batch management | INV-01, INV-02, INV-03, PRC-01 | Batch-wise stock with movement ledger, FEFO |
| Expiry management | INV-04, INV-05, RET-04, RPT-05, MKT-07 | Block expired, near-expiry dashboard, expiry returns |
| Purchase management | PUR-01, PUR-02, PUR-03, PUR-04, PUR-07, PUR-11 | PO, invoice, GRN, CSV import, reorder |
| Supplier returns | RET-03, RET-04, MKT-04 | Purchase returns, expiry/breakage claims, debit notes |
| Customer ledger | PTY-06, ACC-01, ACC-09, CRM-01 | Ledger, receipts, ageing, customer history |
| GST workflows | GST-01, GST-02, GST-03, GST-04, GST-05, GST-06 | Tax calc, HSN summary, GSTR exports, e-invoice/e-way |
| Accounting | ACC-03, ACC-04, ACC-06, ACX-01, ACX-03, ACX-07, ACX-14, ACX-15, ACX-16, ACX-17 | Double entry, vouchers, books, final accounts, ledger groups, default chart of accounts, posting rules |
| Multi-branch | PLT-02, PLT-03, INV-08, MKT-06 | Companies, branches, warehouses, transfers |
| Offline operation | POS-15, DSK-02, DSK-05 | Desktop offline billing with safe sync |
| Desktop navigation & keyboard | NAV-01, NAV-02, NAV-03, NAV-04, NAV-05, MKT-08, POS-01 | Sidebar, desktop menu bar, command search, global and screen shortcuts, per-user customisation |
| Distributor ordering ecosystem | MKT-03, WHS-10 | Retailer → distributor ordering between Marunthagam tenants |
| Prescription handling | POS-06, CMP-01, CMP-03, PTY-05 | Rx capture, H1 register, doctor master |
| Salesman management | DOC-04, WHS-09, DOC-03, MOB-02 | Salesman master, commission, field app |
| Centralized chain dashboard | MKT-10, RPT-10, RPT-01 | Consolidated multi-branch dashboard |
| Complaints & customer care | CRM-02, CRM-01 | Added after the sidebar review |
| Navigation | NAV-01, NAV-02 | Sidebar from NAVIGATION.md, command search |
| Generic substitution | CAT-09, CAT-15, POS-16, POS-23, POS-24 | Same-salt alternatives, one-click generic conversion; added after the competitor review |
| Service billing | POS-26 | Non-stock services with SAC |
| Supplier terms | PTY-11, PTY-14, PUR-16, PUR-18 | Rate contracts, PDF bill import, distributor marketplace |
| Payments & reconciliation | POS-07, POS-08, ACC-07, ACC-11, ACC-12, ACC-13 | Gateway, dynamic UPI, auto reconciliation |
| Home delivery & fleet | POS-18, DLV-01, DLV-02, DLV-03, MOB-04 | Rider assignment, tracking, fleet |
| Online channels | INT-06, OMN-01, OMN-02, OMN-03, OMN-04 | Store page, customer app, ONDC / marketplaces, WhatsApp orders |
| Loyalty & promotions | PTY-08, CRM-04, CRM-05, CRM-08, CRM-09 | Points, membership plans, vouchers, flash sales |
| Healthcare integrations | INT-07, INT-08, INT-09 | ABHA, EMR, HMIS |
| Access security | PLT-07, PLT-11, PLT-20 | Permissions, device registration, network allowlist |
| AI & staff training | AIA-01, ANX-05, MKT-09, ADM-13 | Assistant, insights, training |
| AI assistant (shared LLM, tenant-safe) | AIA-01, AIA-02, AIA-03, AIA-04, AIA-05, AIA-06, AIA-07, AIA-08, AIA-09, AIA-10, AIA-11, AIA-12 | Read-only typed tools, Groq adapter, privacy, guards, quotas, audit, optional RAG (AI_ASSISTANT.md) |
| Product data & barcode lookup (India) | CAT-10, INT-11, INT-12, CAT-22, CAT-23, CAT-24, CAT-04 | Indian medicine database: unknown-barcode lookup, create-form pre-fill |
| Licensing (sell and switch on Marunthagam) | LIC-01 … LIC-11, PLT-14, PLT-15 | Super admin issues keys, buyer activates, plan limits and expiry enforced, offline certificate |
| Drug reference | INT-10, CAT-21 | openFDA labels by salt, reference only |
