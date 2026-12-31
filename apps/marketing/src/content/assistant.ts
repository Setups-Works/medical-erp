/*
 * The assistant (docs/architecture/AI_ASSISTANT.md, AIA-01 to AIA-12): built, off until the owner accepts a notice, and it needs an AI provider
 * on the server. It reads; it never writes. The questions are the ones the app suggests; the figures are invented.
 */
export type Answer = { q: string; match: string[]; text: string; card?: { title: string; head: string[]; rows: string[][]; total?: [string, string] }; used: string; link?: string };

export const answers: Answer[] = [
  {
    q: "What expires in the next 60 days?", match: ["expir", "expiry", "60 days", "short"],
    text: "Three batches expire in the next 60 days, worth ₹2,840.00 at cost. Paracetamol 650 is the largest.",
    card: { title: "Expiring in 60 days", head: ["Batch", "Expiry", "At cost"], rows: [["Paracetamol 650, PX198", "01/27", "₹1,480.00"], ["Cetirizine 10, CT101", "01/27", "₹820.00"], ["ORS sachet, OR061", "02/27", "₹540.00"]], total: ["Total", "₹2,840.00"] },
    used: "Batches by expiry, Main Road",
  },
  {
    q: "How were sales this week compared with last week?", match: ["sales", "week", "sold more", "compare"],
    text: "Sales are ₹1,12,400.00 so far this week, ₹8,900.00 more than last week, from 18 more bills.",
    card: { title: "Sales, week by week", head: ["Week", "Bills", "Net sales"], rows: [["This week", "412", "₹1,12,400.00"], ["Last week", "394", "₹1,03,500.00"]], total: ["More this week", "₹8,900.00"] },
    used: "Sales register, 14 to 20 Dec, Main Road",
  },
  {
    q: "Which items are below their reorder level?", match: ["reorder", "low", "running out", "below"],
    text: "Three items are below their reorder level. Metformin 500 has the least left.",
    card: { title: "Below reorder level", head: ["Medicine", "In stock", "Level"], rows: [["Metformin 500", "4", "30"], ["Telmisartan 40", "11", "25"], ["ORS sachet", "18", "40"]] },
    used: "Stock levels, Main Road",
  },
  {
    q: "Cancel bill 417", match: ["cancel", "delete", "change", "remove", "add stock", "edit"],
    text: "I can’t change anything, I can only read. You can cancel a bill yourself from its own page, if you’re allowed to.",
    used: "No figures were looked up", link: "Open the bill",
  },
];

export const rules = [
  { t: "It reads. It never touches.", d: "No posting, editing, cancelling or sending. Ask it to and it points you to the right screen." },
  { t: "It can’t make up a number", d: "Every figure comes from your own records. If the words contain a figure the records don’t, you get the table instead." },
  { t: "It sees what you may see", d: "A person without access to sales gets no sales answers. The same permissions as every other screen." },
  { t: "Off until you say so", d: "The owner reads a notice about what is sent and to whom, then switches it on. Or never does." },
];

export const sent = {
  goes: ["The question, with phone numbers, emails and ID numbers taken out", "Medicine names, batches and quantities", "The amounts needed for that answer"],
  stays: ["Customer and patient details", "Prescriptions and doctors", "The schedule registers", "GSTIN, PAN and bank details", "Party names, unless you allow them"],
};

export const can = [
  { t: "Sales, any way you slice them", d: "By day, week or month, against last week or last year.", icon: "chat" },
  { t: "What sells most", d: "By quantity or value, for any period up to a year.", icon: "spark" },
  { t: "How the money came in", d: "Cash, UPI, card and credit, added up for you.", icon: "check" },
  { t: "What’s about to expire", d: "Batch by batch, with what they cost you.", icon: "clock" },
  { t: "What to reorder", d: "Everything that has slipped below its level.", icon: "box" },
  { t: "What a bill would come to", d: "Two strips of this and one of that, with GST. A quote, not a bill.", icon: "file" },
  { t: "Your own documents", d: "Upload your return policy or a supplier’s terms and ask about them. The answer names the page.", icon: "search" },
] as const;

/** Clever parts that use no AI. Kept apart so the page doesn't call arithmetic intelligence. */
export const arithmetic = [
  { t: "Order suggestions", d: "From stock, reorder levels, open orders and recent sales." },
  { t: "Who is due for a refill", d: "From the usual gap between a customer’s own purchases." },
  { t: "Odd patterns", d: "Nine rules with limits you set, for cancellations, reprints and more." },
  { t: "Reading a photographed bill", d: "Text is read on your own computer, and you check every column." },
];
