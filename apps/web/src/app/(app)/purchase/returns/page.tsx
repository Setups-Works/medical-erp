import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierReturnsScreen } from "@/features/returns/components/SupplierReturnsScreen";

export const metadata: Metadata = { title: "Supplier returns" };

// PAGES.md route /purchase/returns?supplier=[id]: a plain query string, so no id-in-path workaround is needed (ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SupplierReturnsScreen />
    </Suspense>
  );
}
