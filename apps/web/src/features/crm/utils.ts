/** Where to open a customer's purchase history (PAGES.md route /crm/customers/[id]; the id is a query parameter, ADR-0003). */
export const customerHistoryHref = (id: string) => `/crm/customers/detail/?id=${encodeURIComponent(id)}`;

/** Where to open a sales invoice (PAGES.md route /sales/invoices/[id]). */
export const invoiceHref = (id: string) => `/sales/invoices/detail/?id=${encodeURIComponent(id)}`;

/** Where to open a prescription's details; the access purpose chosen here is carried over so it is not asked twice. */
export const prescriptionHref = (id: string, purpose: string) => `/compliance/prescriptions/detail/?id=${encodeURIComponent(id)}&purpose=${encodeURIComponent(purpose)}`;

/** "every 30 days" / "every day" for the typical gap between two purchases; a description of the past, never a promise. */
export function typicalGapText(days: number | undefined): string {
  if (days == null) return "";
  return days === 1 ? "about every day" : `about every ${days} days`;
}

/** What the page says about the refill pattern, always: it records what happened, it does not predict. */
export const REFILL_DISCLAIMER = "This lists what was bought in the past and how far apart the purchases were. It does not tell you when a customer will run out, and nothing is sent to the customer.";

/** What a settled credit note is called; the codes are the API's (settlement modes are a platform list), unknown ones show as they are. */
export function settleModeText(code: string | undefined): string {
  if (!code) return "";
  return code
    .toLowerCase()
    .split("_")
    .map((w, i) => (i === 0 ? w.charAt(0).toUpperCase() + w.slice(1) : w))
    .join(" ");
}
