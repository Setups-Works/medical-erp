/**
 * Where the document that made a voucher is read (ACX-13). Only routes the app has: a sales invoice has its own page; the other documents are read on
 * their list, narrowed by what the page can narrow by. A source this table doesn't know gets no link (the voucher sheet still shows its type).
 */
const SOURCES: Record<string, { label: string; href: (id: string) => string }> = {
  SALES_INVOICE: { label: "Sales invoice", href: (id) => `/sales/invoices/detail/?id=${encodeURIComponent(id)}` },
  PURCHASE_INVOICE: { label: "Purchase invoice", href: () => "/purchase/invoices/" },
  SUPPLIER_PAYMENT: { label: "Supplier payment", href: () => "/finance/payments/" },
  CUSTOMER_RECEIPT: { label: "Customer receipt", href: () => "/finance/receipts/?type=collection" },
  PARTY_ADJUSTMENT: { label: "Party adjustment", href: () => "/finance/ledgers/customers/" },
  CASH_ENTRY: { label: "Cash entry", href: () => "/finance/expenses/" },
};

export const sourceLabel = (type: string | undefined): string => SOURCES[type ?? ""]?.label ?? (type ?? "").replaceAll("_", " ").toLowerCase();
export const sourceHref = (type: string | undefined, id: string | undefined): string | null => (type && id && SOURCES[type] ? SOURCES[type].href(id) : null);
export const ledgerHref = (id: string) => `/finance/ledger/?id=${encodeURIComponent(id)}`;
