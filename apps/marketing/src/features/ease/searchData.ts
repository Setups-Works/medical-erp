/** Sections and their order as in the app's own search (apps/web/src/features/search/utils.ts). Names and figures are invented. */
export const kinds = ["Go to", "Medicines", "Customers", "Suppliers", "Sales bills", "Purchase bills"] as const;
export type Kind = (typeof kinds)[number];
export type Hit = { kind: Kind; t: string; hint: string; also?: string; rows: [string, string][] };

const page = (t: string, hint: string, also: string, keys: string): Hit => ({ kind: "Go to", t, hint, also, rows: [["Opens", t], ["Found under", hint], ["Shortcut", keys]] });
const medicine = (t: string, salt: string, pack: string, stock: string, exp: string): Hit => ({ kind: "Medicines", t, hint: `${salt}, ${pack}`, rows: [["Salt", salt], ["Pack", pack], ["In stock", stock], ["Next expiry", exp]] });

export const hits: Hit[] = [
  page("Stock overview", "Inventory", "இருப்பு மேலோட்டம் स्टॉक अवलोकन", "G K"),
  page("Expiry management", "Inventory", "காலாவதி மேலாண்மை एक्सपायरी प्रबंधन", "G X"),
  page("Purchase orders", "Purchase", "கொள்முதல் ஆர்டர்கள் खरीद ऑर्डर", "G Q"),
  page("Sales invoices", "Sales", "விற்பனை பில்கள் बिक्री बिल", "G I"),
  page("Customers", "Masters", "வாடிக்கையாளர்கள் ग्राहक", "G C"),
  medicine("Pantoveda 40", "Pantoprazole 40 mg", "strip of 15", "26 strips", "01/28"),
  medicine("Panrelief 650", "Paracetamol 650 mg", "strip of 10", "84 strips", "08/28"),
  medicine("Zerinova 10", "Cetirizine 10 mg", "strip of 10", "18 strips", "03/28"),
  medicine("Telmivora 40", "Telmisartan 40 mg", "strip of 15", "31 strips", "05/28"),
  { kind: "Customers", t: "Kavitha R", hint: "98xxxxxx12", rows: [["Last visit", "18 Dec"], ["Balance", "₹0.00"], ["Usual doctor", "Dr Anand"]] },
  { kind: "Customers", t: "Pandian S", hint: "90xxxxxx47", rows: [["Last visit", "21 Dec"], ["Balance", "₹240.00"], ["Usual doctor", "Dr Meera"]] },
  { kind: "Suppliers", t: "Kaveri Pharma", hint: "Linked by code", rows: [["To pay", "₹12,480.00"], ["Last bill", "19 Dec"], ["Stock and price", "Live"]] },
  { kind: "Suppliers", t: "Vaigai Drug House", hint: "Linked by code", rows: [["To pay", "₹8,150.00"], ["Last bill", "22 Dec"], ["Stock and price", "Live"]] },
  { kind: "Sales bills", t: "INV/26-27/001042", hint: "Pandian S, ₹490.00", rows: [["Customer", "Pandian S"], ["Total", "₹490.00"], ["Paid by", "UPI"]] },
  { kind: "Purchase bills", t: "KP/2210", hint: "Kaveri Pharma, ₹6,204.00", rows: [["Supplier", "Kaveri Pharma"], ["Total", "₹6,204.00"], ["Lines", "14"]] },
];
