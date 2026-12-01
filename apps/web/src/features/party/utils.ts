import type { Supplier } from "@meno/api-client";

/** "30 days credit" from the supplier's credit days; nothing when none is recorded (the API leaves it empty). */
export function creditText(supplier: Pick<Supplier, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "";
  return days === 1 ? "1 day credit" : `${days} days credit`;
}

/** Plain words for the party type the API sends (CUSTOMER = retail customer, RETAILER = wholesale buyer). */
export function partyTypeLabel(type: string): string {
  return type === "RETAILER" ? "Retailer" : "Customer";
}
