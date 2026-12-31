/* Copy of the distributor network shared by its page and the comparison pop-up. */

/** Where an offer can come from. Stock is live only for distributors linked on Marunthagam. */
export const ways = [
  { t: "Linked by code", tag: "Live", d: "They use Marunthagam too. Their rate for you, scheme and stock are read at the moment you search, and your order goes straight in." },
  { t: "From their price list", tag: "Dated", d: "They send a CSV or PDF list. Load it once, match the names, and their offers join the search with the date of the list beside them." },
  { t: "From an agreed rate", tag: "Fixed", d: "You settled a rate for a period. It is compared with everyone else’s, so you know when the deal has gone stale." },
];

/** What happens between pressing the button and the order arriving. */
export const safe = [
  { t: "The price moved? Nothing is ordered.", d: "Prices are checked again when you press the button. If one has changed, you see the new figure and decide." },
  { t: "One failed? Only that one is retried.", d: "Orders that went through stay as they are. Press again and nobody gets the same order twice." },
  { t: "Their names, your names", d: "Medicines are matched by barcode, then by name, pack and maker. Match an odd one by hand once and it is remembered." },
  { t: "Leave when you like", d: "Either side can end the link. Orders already placed stay in both sets of records." },
];
