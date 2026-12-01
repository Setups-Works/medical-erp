import type { Supplier } from "@meno/api-client";

/** "30 days credit" from the supplier's credit days; nothing when none is recorded (the API leaves it empty). */
export function creditText(supplier: Pick<Supplier, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "";
  return days === 1 ? "1 day credit" : `${days} days credit`;
}
