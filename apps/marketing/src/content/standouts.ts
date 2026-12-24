import type { NavLink } from "./site";

/*
 * What Marunthagam does beyond billing and stock. Say what it does, never "nobody else has this": we haven't checked every
 * product (docs/product/research/COMPETITOR_AUDIT.md). Each line is built; check CURRENT_STATE.md before adding one.
 */
export type HighlightId = "connect" | "compare" | "swap" | "move" | "signals" | "outage" | "verify" | "practise";
/** `t` and `d` are on the card; `lead`, `more` and `points` are in the summary it opens. */
export type Standout = { id: HighlightId; t: string; d: string; lead: string; more: string; points: string[]; link: NavLink };

/** The short list on the home page. */
export const highlights: Standout[] = [
  { id: "connect", t: "Link with a code", d: "A distributor gives you a 12-letter code. Enter it once and their price and stock for you are on your screen.",
    lead: "One code, two businesses.", more: "Your distributor makes a one-time code and decides what you can see. You type it in, and from then on your purchase order arrives as their sales order.",
    points: ["Your own rate, discount and scheme", "They never see your stock, prices or customers", "Either side can end the link"],
    link: { label: "See how linking works", href: "/network/#connect" } },
  { id: "compare", t: "Compare before you order", d: "One search shows every distributor’s rate, discount, scheme and stock, with the real cost of a strip.",
    lead: "The cheapest rate isn’t always the cheapest strip.", more: "Free strips and discounts are worked into one cost for the quantity you need, and a distributor who is short drops to the bottom.",
    points: ["Live stock from distributors you link with", "Others compared from their price list, with its date", "One basket, a separate order to each"],
    link: { label: "Compare distributors", href: "/network/#compare" } },
  { id: "swap", t: "The whole bill, for less", d: "Cheaper brands with the same salt and strength, for every line at once. A person agrees to each switch.",
    lead: "Same salt, same strength, smaller bill.", more: "Every line that has a cheaper brand is shown together, with what the customer would save, before anything changes.",
    points: ["The pharmacist and the customer agree to each switch", "Prescription medicines stay as prescribed by default", "Every line at once, not one by one"],
    link: { label: "Lower a bill", href: "/different/#swap" } },
  { id: "move", t: "Move it before it expires", d: "Short-dated stock at one branch is offered to the branch that can still sell it.",
    lead: "One branch’s waste is another’s sale.", more: "Stock that won’t sell in time is offered to the branch that needs it most, with the number of strips worked out for you.",
    points: ["Based on what each branch really sells", "Left alone if its own branch can clear it", "Create the transfer from the suggestion"],
    link: { label: "Try moving stock", href: "/different/#move" } },
  { id: "signals", t: "Notice odd patterns early", d: "Nine rules watch for things like repeated cancellations and cash shortfalls. You set the limits.",
    lead: "A quiet word, before it’s a loss.", more: "Each rule counts what one person did in a week and tells you when it reaches the limit you chose.",
    points: ["Nine rules, each with your own limit", "Covers cancelled bills, reprints and returns", "A reason to look, not proof of anything"],
    link: { label: "Set a limit", href: "/different/#signals" } },
  { id: "outage", t: "Bill through an outage", d: "The counter app signs and keeps each bill, then sends it once when the line is back.",
    lead: "The internet can drop. The queue can’t.", more: "Everything needed for an ordinary bill already sits on the counter computer, so walk-in sales by cash, UPI or card carry on.",
    points: ["The same prices, batches and GST", "A provisional slip for the customer", "Prescription and credit sales wait for the line"],
    link: { label: "Switch it off", href: "/offline/" } },
  { id: "verify", t: "A bill anyone can check", d: "Scan the QR on a printed invoice to see whether it is genuine or was cancelled.",
    lead: "Every printed invoice carries its own QR code.", more: "Scanning it opens a page that says whether the bill is real and still valid, with its number, date, shop and total.",
    points: ["Shows if a bill was cancelled later", "No customer name", "No medicines"],
    link: { label: "Scan a bill", href: "/different/#verify" } },
  { id: "practise", t: "Practise without fear", d: "New staff bill in a separate practice company. Its bills say they aren’t real.",
    lead: "A shop where mistakes cost nothing.", more: "New staff get a separate practice company with sample medicines, a supplier and a customer already in it.",
    points: ["Four guided steps to a first bill", "Every bill is marked as practice", "Kept out of your real reports"],
    link: { label: "More like this", href: "/different/#more" } },
];

export const groups: { title: string; items: { t: string; d: string }[] }[] = [
  {
    title: "For the owner",
    items: [
      { t: "Your shop on one phone page", d: "Today’s figures, low stock, near expiry and dues. Approve or refuse a request right there." },
      { t: "Who may be leaving", d: "Customers who have stopped coming, are buying less, or pay later than they used to. Tap one to see the bills." },
      { t: "Ask a question", d: "A read-only assistant answers from your own figures. It stays off until you switch it on." },
      { t: "A health check", d: "Counters that haven’t synced, imports that failed, licences about to lapse and the last backup, on one page." },
    ],
  },
  {
    title: "For the counter",
    items: [
      { t: "Bill from a phone", d: "Scan with the camera, take the payment, print on a Bluetooth printer. For a queue, or a stall. It needs a connection." },
      { t: "“Call me when it comes”", d: "Note who asked for a missing medicine. It joins the shortage list, and they hear when stock arrives." },
      { t: "Whose medicine is due", d: "A list of regular customers and when each will probably need the next strip." },
      { t: "A better price before it expires", d: "Set a discount for short-dated batches and the counter suggests it on those lines only." },
      { t: "Your own keys", d: "Change any shortcut to suit your hands. It follows you to every counter." },
      { t: "Training with a certificate", d: "Twelve short lessons with quizzes, chosen by what each person is allowed to do." },
    ],
  },
  {
    title: "For purchasing",
    items: [
      { t: "Photograph the bill", d: "The browser reads a photo or scan of a supplier’s bill on your own computer. You check every column before it is used." },
      { t: "Bills by email", d: "Suppliers mail their bill file to an address of yours, and it waits as a draft with changed rates marked." },
      { t: "One order for the chain", d: "Branches ask, head office combines the requests and buys once." },
      { t: "Hold them to the deal", d: "Save the rate, discount and free goods a supplier agreed to. A bill that breaks the deal is marked." },
      { t: "Two people for a bank change", d: "Switch this on, and changed supplier bank details wait until a second person approves them." },
      { t: "Price ceiling warning", d: "Record the government’s ceiling for a medicine and be warned when a batch is above it." },
    ],
  },
  {
    title: "For your customers",
    items: [
      { t: "Where is my delivery?", d: "A private link shows each step, the amount to pay and, once it is on the way, the rider on a map." },
      { t: "Time for your tablet", d: "WhatsApp reminders at the hours a patient takes a medicine. Only if they said yes, and they can stop at any time." },
      { t: "How did we do?", d: "A feedback link with the bill. A poor answer goes on a list for someone to follow up." },
      { t: "Gift vouchers and flash sales", d: "Sell a voucher and spend it over several bills, or set a price that lasts only a few hours." },
    ],
  },
  {
    title: "For distributors and hospitals",
    items: [
      { t: "Sub-stockists", d: "What you sent them, what they sold on, their claims and their commission, settled for the period." },
      { t: "Scheme claims", d: "Free goods you gave on a manufacturer’s behalf, added up and claimed back." },
      { t: "A portal for the rest", d: "Retailers who use other software, or none, order from a web link you send them." },
      { t: "Hospital pharmacy", d: "Ward requests, bills against an admission, and one final bill split between patient and insurer." },
    ],
  },
];
