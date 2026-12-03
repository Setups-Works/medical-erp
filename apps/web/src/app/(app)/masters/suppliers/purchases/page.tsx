import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierPurchasesScreen } from "@/features/party/components/SupplierPurchasesScreen";

export const metadata: Metadata = { title: "Supplier purchases" };

// PAGES.md route /masters/suppliers/[id]/purchases; served as /masters/suppliers/purchases?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierPurchasesScreen />
    </Suspense>
  );
}
