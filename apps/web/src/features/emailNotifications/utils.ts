export type EmailKind = "invoices" | "reports" | "alerts";

/** The kinds of email the business can allow, as NTF-02 names them. */
export const EMAIL_KINDS: { key: EmailKind; label: string; description: string }[] = [
  { key: "invoices", label: "Invoices", description: "Bills and credit notes sent to customers." },
  { key: "reports", label: "Reports", description: "Reports you choose to send to yourself or your team." },
  { key: "alerts", label: "Alerts", description: "Low stock, near expiry and other alerts, as email." },
];
