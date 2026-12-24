/*
 * Sample figures of the hero dashboard, laid out like docs/design/mockups/dashboard-demo.html. Whole rupees. Totals, credit
 * and collections are worked out from the bars, so every number on the screen agrees with the others. All names invented.
 */
type Bar = readonly [label: string, sales: number, purchases: number];
type Period = { value: string; label: string; versus: string; bars: readonly Bar[]; /** Bars that count; the rest are shown for comparison. */ last?: number; margin: string; change: [sales: string, purchases: string, margin: string]; paid: [upi: number, cash: number, card: number] };

const week: readonly Bar[] = [["Fri", 61300, 22400], ["Sat", 73850, 40300], ["Sun", 38600, 800], ["Mon", 48240, 31200], ["Tue", 52960, 12600], ["Wed", 45100, 28750], ["Today", 57640, 26930]];

export const periods: readonly Period[] = [
  { value: "today", label: "Today", versus: "yesterday", bars: week, last: 1, margin: "21.8%", change: ["+27.8%", "−6.3%", "+0.6 pts"], paid: [26514, 16139, 8070] },
  { value: "week", label: "7 days", versus: "last week", bars: week, margin: "22.4%", change: ["+6.2%", "−2.4%", "+0.3 pts"], paid: [173740, 105750, 52880] },
  { value: "month", label: "30 days", versus: "30 days before", bars: [["25–30 Nov", 298400, 171300], ["1–6 Dec", 331250, 148900], ["7–12 Dec", 305700, 139600], ["13–18 Dec", 322900, 165250], ["19–24 Dec", 316390, 140580]], margin: "22.1%", change: ["+4.1%", "+1.7%", "−0.2 pts"], paid: [724330, 440900, 220450] },
];

export function figures(p: Period) {
  const counted = p.last ? p.bars.slice(-p.last) : p.bars;
  const sales = counted.reduce((sum, b) => sum + b[1], 0);
  const collected = p.paid.reduce((sum, n) => sum + n, 0);
  return { sales, purchases: counted.reduce((sum, b) => sum + b[2], 0), collected, modes: [["UPI", p.paid[0]], ["Cash", p.paid[1]], ["Card", p.paid[2]], ["Credit", sales - collected]] as const };
}

export const expiring = [
  { name: "Pantoveda 40", batch: "PT0922", exp: "01/27", qty: 24, days: 38 },
  { name: "Cefimora 200", batch: "CF2291", exp: "02/27", qty: 60, days: 66 },
  { name: "Zerinova 10", batch: "ZN118", exp: "03/27", qty: 45, days: 97 },
];

export const low = [
  { name: "Calciora D3", left: 8, at: 30 },
  { name: "Telmivora 40", left: 12, at: 40 },
  { name: "ORS sachet", left: 38, at: 60 },
];

/** Side menu entries and the module (content/modules.ts) each one opens. Icons are simple 24-unit outlines. */
export const menu = [
  { label: "Dashboard", slug: null, d: "M3 3h7v9H3zM14 3h7v5h-7zM14 12h7v9h-7zM3 16h7v5H3z" },
  { label: "Sales", slug: "billing", d: "M5 3v18l2.3-1.500 2.300 1.500 2.400-1.500 2.400 1.500 2.300-1.500L19 21V3zM9 8h6M9 12h6" },
  { label: "Purchase", slug: "purchase", d: "M3 4h2l2.500 11h10.500l2-8H6M9 20h.01M17 20h.01" },
  { label: "Inventory", slug: "inventory", d: "M21 8l-9-5-9 5v8l9 5 9-5zM3 8l9 5 9-5M12 13v8" },
  { label: "Wholesale", slug: "wholesale", d: "M3 17V6h11v11H9M14 9h4l3 4v4h-2M5 17h2M7 19h.01M17 19h.01" },
  { label: "Finance", slug: "accounting", d: "M3 21h18M5 18v-7M10 18v-7M14 18v-7M19 18v-7M3 8l9-5 9 5z" },
  { label: "Customers", slug: "customers", d: "M12 20S4 15.500 4 9.500A4.300 4.300 0 0 1 12 7a4.300 4.300 0 0 1 8 2.500C20 15.500 12 20 12 20z" },
  { label: "Reports", slug: "reports", d: "M4 3v18h17M9 17v-4M13 17V8M17 17v-6" },
  { label: "GST", slug: "gst", d: "M12 3l8 3v6c0 5-3.500 7.800-8 9-4.500-1.200-8-4-8-9V6zM9 12l2 2 4-4" },
  { label: "Administration", slug: "administration", d: "M4 7h9M19 7h1M4 17h1M11 17h9M16 5v4M8 15v4" },
] as const;
