/*
 * One morning at an invented shop. Whole paise. Everything on the screen (takings, drawer, payment split, shelf, refills) is worked out
 * from `opening` plus the bills saved so far, so the parts always agree.
 */
export type Pay = "UPI" | "Cash" | "Card";
export type Bill = { no: number; who: string; what: string; pay: Pay; paise: number; counter: 1 | 2; takes?: Record<string, number>; refill?: string };

export const opening = {
  float: 200_000,
  bills: 62,
  paid: { UPI: 931_000, Cash: 648_000, Card: 245_000 } satisfies Record<Pay, number>,
  /** Takings by the hour; the last one is the hour we are in. */
  hours: [["9", 342_000], ["10", 864_000], ["11", 618_000]] as [string, number][],
};
/** The same weekday last week, drawn behind today. */
export const usual: [string, number][] = [["9", 298_000], ["10", 751_000], ["11", 902_000], ["12", 684_000], ["1", 412_000], ["2", 236_000], ["3", 388_000], ["4", 540_000], ["5", 826_000], ["6", 1_148_000], ["7", 1_262_000], ["8", 794_000]];

export const earlier: Bill[] = [
  { no: 417, who: "Walk-in", what: "Paracetamol 650, 2 more", pay: "UPI", paise: 13_560, counter: 1 },
  { no: 416, who: "Ravi K.", what: "Cefimora 200", pay: "Cash", paise: 32_000, counter: 2 },
  { no: 415, who: "Anitha S.", what: "Refill, 4 medicines", pay: "Card", paise: 114_800, counter: 2 },
  { no: 414, who: "Walk-in", what: "Zerinova 10 × 2", pay: "Cash", paise: 7_600, counter: 1 },
];

export const next: Bill[] = [
  { no: 418, who: "Meena V.", what: "Metformin refill", pay: "UPI", paise: 41_200, counter: 2, refill: "Meena V." },
  { no: 419, who: "Walk-in", what: "ORS sachet × 4", pay: "Cash", paise: 8_800, counter: 1, takes: { "ORS sachet": 4 } },
  { no: 420, who: "Joseph A.", what: "Telmivora 40 × 2", pay: "Card", paise: 28_900, counter: 2, takes: { "Telmivora 40": 2 } },
  { no: 421, who: "Walk-in", what: "Pantoveda 40 × 2", pay: "Cash", paise: 17_650, counter: 1, takes: { "Pantoveda 40": 2 } },
  { no: 422, who: "Lakshmi N.", what: "Blood pressure refill", pay: "UPI", paise: 63_840, counter: 2, refill: "Lakshmi N." },
  { no: 423, who: "Walk-in", what: "Calciora D3", pay: "UPI", paise: 14_250, counter: 1, takes: { "Calciora D3": 1 } },
];

export const refills = [
  { who: "Meena V.", what: "Metformin 500" },
  { who: "Lakshmi N.", what: "Telmivora 40" },
  { who: "Suresh P.", what: "Thyroxine 50" },
];
/** Refills due today beyond the three shown. */
export const otherRefills = 3;
export const shortDated = [
  { name: "Pantoveda 40", batch: "PT0922", exp: "01/27", qty: 24 },
  { name: "Cefimora 200", batch: "CF2291", exp: "02/27", qty: 60 },
  { name: "Zerinova 10", batch: "ZN118", exp: "03/27", qty: 45 },
];
export const low = [
  { name: "Calciora D3", left: 8, at: 30 },
  { name: "Telmivora 40", left: 12, at: 40 },
  { name: "ORS sachet", left: 38, at: 60 },
];
