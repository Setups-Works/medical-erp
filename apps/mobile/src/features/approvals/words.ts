import { formatDate, formatTimeInZone, isoDateInZone } from "@marunthagam/ui/format";
import { translate } from "@marunthagam/ui/i18n";
import type { IconName } from "@/ui";

export const ZONE = "Asia/Kolkata";

const ICONS: Record<string, IconName> = { PURCHASE: "shopping-cart", DISCOUNT: "receipt", RETURN: "return", STOCK_ADJUSTMENT: "boxes", CREDIT_OVERRIDE: "credit-card" };
export const iconOf = (type: string | undefined): IconName => ICONS[type ?? ""] ?? "file";

/** "9:12 am" today, the date for a day before. The time is asked for by itself: phones put it after the date in different ways. */
export function whenOf(iso: string | undefined, now = new Date()): string {
  if (!iso) return "";
  const day = isoDateInZone(ZONE, new Date(iso));
  return day === isoDateInZone(ZONE, now) ? formatTimeInZone(iso, ZONE) : formatDate(day);
}

/** "Asked by Arun, Anna Nagar, 9:12 am". */
export const byWhom = (label: "Asked by" | "Decided by", ...parts: (string | undefined)[]) => `${translate(label)} ${parts.filter(Boolean).join(", ")}`;
