import type { Supplier, SupplierDetail } from "@meno/api-client";

/** "30 days credit" from the supplier's credit days; nothing when none is recorded (the API leaves it empty). */
export function creditText(supplier: Pick<Supplier, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "";
  return days === 1 ? "1 day credit" : `${days} days credit`;
}

/** Where to open a supplier's details. A static export can't pre-render ids, so the id is a query parameter (ADR-0003). */
export const supplierHref = (id: string) => `/masters/suppliers/detail/?id=${encodeURIComponent(id)}`;

/** Where to open a customer's details (same static-export reason as suppliers). */
export const customerHref = (id: string) => `/masters/customers/detail/?id=${encodeURIComponent(id)}`;

/** "Maharashtra (27)" from the state name and GST code; just the code when the name is unknown; nothing when neither. */
export function stateText(supplier: Pick<SupplierDetail, "stateCode" | "stateName">): string {
  const { stateCode, stateName } = supplier;
  if (stateName && stateCode) return `${stateName} (${stateCode})`;
  return stateName || stateCode || "";
}

/** "30 days" for the Business card; "Not set" when no credit period is recorded (0 is a real value: "0 days"). */
export function creditDaysText(supplier: Pick<SupplierDetail, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "Not set";
  return days === 1 ? "1 day" : `${days} days`;
}

/** Plain words for the party type the API sends (CUSTOMER = retail customer, RETAILER = wholesale buyer). */
export function partyTypeLabel(type: string): string {
  return type === "RETAILER" ? "Retailer" : "Customer";
}

/** Where to open a supplier's purchase history (same static-export reason as the details page). */
export const supplierPurchasesHref = (id: string) => `/masters/suppliers/purchases/?id=${encodeURIComponent(id)}`;

/** Where to open a supplier's price list (same static-export reason as the details page). */
export const supplierPricesHref = (id: string) => `/masters/suppliers/prices/?id=${encodeURIComponent(id)}`;
