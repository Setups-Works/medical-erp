import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierDetailsScreen } from "@/features/party/components/SupplierDetailsScreen";

export const metadata: Metadata = { title: "Supplier" };

// PAGES.md route /masters/suppliers/[id]; served as /masters/suppliers/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierDetailsScreen />
    </Suspense>
  );
}
