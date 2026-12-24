"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { Segmented } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { CustomerClaimsScreen } from "./CustomerClaimsScreen";
import { SupplierClaimsScreen } from "./SupplierClaimsScreen";

const SUPPLIERS = "suppliers";
const RETAILERS = "retailers";

/**
 * Return claims tracking (/purchase/claims; the Hub rows "Supplier claims", "Expiry claims" and "Return claims tracking"
 * are this one page): every claim until it is settled, in two views. "Suppliers": expiry and breakage claims on suppliers,
 * settled by the supplier's credit note (RET-04). "Retailers": short supply, damage and rate-difference claims from
 * customers, resolved by our credit note (WHS-13). The view is in the address (?view=retailers). The retailer view is only
 * offered to people with returns.customerclaim.view, the supplier view to people with returns.claim.view; the API checks
 * every call. Someone who can see only one of them gets that one, with no switch.
 */
export function ClaimsTrackingScreen() {
  const router = useRouter();
  const view = useSearchParams().get("view");
  const permissions = usePermissions();
  const canSuppliers = permissions.has("returns.claim.view");
  const canRetailers = permissions.has("returns.customerclaim.view");
  const showRetailers = view === RETAILERS && canRetailers ? true : !canSuppliers && canRetailers;
  const both = canSuppliers && canRetailers;

  const switcher = both ? (
    <Segmented
      aria-label="Claims on"
      value={showRetailers ? RETAILERS : SUPPLIERS}
      onValueChange={(v) => router.replace(v === RETAILERS ? "/purchase/claims/?view=retailers" : "/purchase/claims/")}
      options={[
        { value: SUPPLIERS, label: "Claims on suppliers" },
        { value: RETAILERS, label: "Claims from retailers" },
      ]}
    />
  ) : undefined;

  return showRetailers ? <CustomerClaimsScreen switcher={switcher} /> : <SupplierClaimsScreen switcher={switcher} />;
}
