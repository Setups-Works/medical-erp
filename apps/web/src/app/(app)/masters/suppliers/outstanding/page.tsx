import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierOutstandingScreen } from "@/features/party/components/SupplierOutstandingScreen";

export const metadata: Metadata = { title: "Supplier outstanding" };

// PAGES.md route /masters/suppliers/[id]/outstanding; served as /masters/suppliers/outstanding?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierOutstandingScreen />
    </Suspense>
  );
}
