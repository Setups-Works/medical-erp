/* Roles from docs/product/VISION.md personas. No invented results. */
export type Role = { id: string; name: string; where: string; title: string; art: string; stat: { k: string; v: string }; points: string[]; edition: "Retail" | "Wholesale" | "Both" };

export const roles: Role[] = [
  { id: "owner", name: "Owner", where: "1–10 branches", title: "Know the day, wherever you are", art: "", stat: { k: "Sales today", v: "₹1,84,250" }, edition: "Both",
    points: ["Today's sales, cash, margin and outstanding in one view", "Stock and expiry control across branches", "Overdue parties at a glance", "Every change audited: who, what, when"] },
  { id: "operator", name: "Billing operator", where: "At the counter", title: "Bill fast and never get blocked", art: "stripes--blue", stat: { k: "Bill time target", v: "< 20 s" }, edition: "Retail",
    points: ["Keyboard-first billing with barcode first", "Right batch picked first-expiry-first-out", "Schedule H1 prompts at the line", "Keeps working when the internet drops"] },
  { id: "inventory", name: "Inventory manager", where: "Stock room", title: "Stock that matches the shelf", art: "stripes--cyan", stat: { k: "Near expiry", v: "14 batches" }, edition: "Both",
    points: ["Quick purchase entry with CSV import", "Expiry returns before the loss", "Reorder levels per branch", "Branch-to-branch transfers"] },
  { id: "accountant", name: "Accountant", where: "Books and GST", title: "Clean data, ready for the CA", art: "", stat: { k: "GSTR-1 data", v: "214 invoices" }, edition: "Both",
    points: ["GST data validated before export", "Ledgers post themselves from bills", "Tally export", "Read-only access for auditors"] },
  { id: "distributor", name: "Wholesale distributor", where: "Orders on credit", title: "Sell on credit without losing control", art: "stripes--pink", stat: { k: "Credit used", v: "₹42,300 / 60k" }, edition: "Wholesale",
    points: ["Orders, price lists and schemes", "Credit limit and days enforced per retailer", "e-Invoice and e-way bill", "Route and collection tracking"] },
];
