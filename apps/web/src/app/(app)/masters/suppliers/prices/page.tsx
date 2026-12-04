import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierPricesScreen } from "@/features/party/components/SupplierPricesScreen";

export const metadata: Metadata = { title: "Supplier price list" };

// PAGES.md route /masters/suppliers/[id]/prices; served as /masters/suppliers/prices?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierPricesScreen />
    </Suspense>
  );
}
