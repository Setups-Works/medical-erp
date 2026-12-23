import { z } from "zod";

export type StoreHour = { day: number; opens: string; closes: string };
const ALL_DAY = "24 hours";
const SPELL = /^(([01][0-9]|2[0-3]):[0-5][0-9])\s*(?:-|–|to)\s*(([01][0-9]|2[0-3]):[0-5][0-9])$/;

/** "09:00-13:00, 17:00-21:00", "24 hours" or nothing (closed). Null when it can't be read. */
export function parseHours(day: number, text: string): StoreHour[] | null {
  const t = text.trim().toLowerCase();
  if (t === "") return [];
  if (t === ALL_DAY) return [{ day, opens: "00:00", closes: "00:00" }];
  const spells = t.split(",").map((part) => SPELL.exec(part.trim()));
  return spells.every((m) => m !== null) ? spells.map((m) => ({ day, opens: m[1] ?? "", closes: m[3] ?? "" })) : null;
}

export const hoursText = (hours: { opens?: string; closes?: string }[]) => hours.map((h) => (h.opens === h.closes ? ALL_DAY : `${h.opens}-${h.closes}`)).join(", ");

/** Store page of a branch (OMN-01): the same limits as StorePageController. */
export const storePageForm = z.object({
  slug: z.string().trim().min(3, "Use 3 to 60 characters.").max(60, "Use 3 to 60 characters.").regex(/^[a-z0-9]+(-[a-z0-9]+)*$/, "Use small letters, numbers and single hyphens."),
  published: z.boolean(),
  about: z.string().trim().max(500, "Use up to 500 characters."),
  whatsapp: z.string().trim().regex(/^([6-9][0-9]{9})?$/, "Enter a 10-digit mobile number."),
  days: z.array(z.object({ text: z.string().refine((v) => (parseHours(1, v)?.length ?? 9) <= 4, { message: "Write it like 09:00-13:00, 17:00-21:00." }) })).length(7),
});
export type StorePageValues = z.infer<typeof storePageForm>;
