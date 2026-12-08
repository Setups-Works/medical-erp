import type { Metadata } from "next";
import { Suspense } from "react";
import { BatchDetailsScreen } from "@/features/inventory/components/BatchDetailsScreen";

export const metadata: Metadata = { title: "Batch" };

// PAGES.md route /inventory/batches/[id]; served as /inventory/batches/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <BatchDetailsScreen />
    </Suspense>
  );
}
