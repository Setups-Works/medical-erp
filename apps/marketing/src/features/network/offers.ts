/*
 * Sample offers and the ranking of the comparison demo. The order follows the product (trade/domain/OfferRank): an offer
 * that is short of stock, free packs included, goes last; among the rest the lowest cost per pack received wins. Stock
 * nobody told us about is not held against an offer. Names and prices are invented.
 */
export type Offer = {
  from: string;
  /** Paise per strip, before GST. */
  rate: number;
  discount?: number;
  scheme?: readonly [buy: number, free: number];
  /** A quantity, only "in" or "out" when the distributor hides the figure, or undefined when a price list doesn't say. */
  stock?: number | "in" | "out";
};

export type Source = { live: boolean; label: string };

export const distributors: Record<string, Source> = {
  "Kaveri Pharma": { live: true, label: "Live" },
  "Vaigai Drug House": { live: true, label: "Live" },
  "Marudham Medicals": { live: true, label: "Live" },
  "Porunai Agencies": { live: false, label: "List of 20 Dec" },
};

export const medicines: { name: string; salt: string; start: number; offers: Offer[] }[] = [
  {
    name: "Telmivora 40", salt: "Telmisartan 40 mg", start: 20,
    offers: [
      { from: "Kaveri Pharma", rate: 7200, scheme: [10, 1], stock: 240 },
      { from: "Vaigai Drug House", rate: 7400, scheme: [20, 4], stock: "in" },
      { from: "Marudham Medicals", rate: 7050, discount: 2, stock: 60 },
      { from: "Porunai Agencies", rate: 6800 },
    ],
  },
  {
    name: "Pantoveda 40", salt: "Pantoprazole 40 mg", start: 10,
    offers: [
      { from: "Kaveri Pharma", rate: 8800, discount: 3, stock: 30 },
      { from: "Vaigai Drug House", rate: 9000, discount: 5, stock: "in" },
      { from: "Marudham Medicals", rate: 8450, stock: 120 },
      { from: "Porunai Agencies", rate: 8600, scheme: [10, 1] },
    ],
  },
  {
    name: "Zerinova 10", salt: "Cetirizine 10 mg", start: 10,
    offers: [
      { from: "Kaveri Pharma", rate: 3100, stock: 8 },
      { from: "Vaigai Drug House", rate: 3200, stock: "out" },
      { from: "Marudham Medicals", rate: 3300, discount: 5, stock: 90 },
      { from: "Porunai Agencies", rate: 3250 },
    ],
  },
];

export type Priced = Offer & { free: number; amount: number; each: number; short: boolean };

export function price(offer: Offer, qty: number): Priced {
  const free = offer.scheme ? Math.floor(qty / offer.scheme[0]) * offer.scheme[1] : 0;
  const amount = Math.round((qty * offer.rate * (100 - (offer.discount ?? 0))) / 100);
  const short = offer.stock === "out" || (typeof offer.stock === "number" && qty + free > offer.stock);
  return { ...offer, free, amount, each: Math.round(amount / (qty + free)), short };
}

export const ranked = (offers: readonly Offer[], qty: number): Priced[] =>
  offers.map((o) => price(o, qty)).sort((a, b) => Number(a.short) - Number(b.short) || a.amount * (qty + b.free) - b.amount * (qty + a.free) || a.from.localeCompare(b.from));

export const stockText = (o: Offer) => (o.stock === undefined ? "Stock not known" : o.stock === "in" ? "In stock" : o.stock === "out" ? "Out of stock" : `${o.stock} in stock`);
