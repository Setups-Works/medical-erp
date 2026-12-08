import type { Metadata } from "next";
import { Suspense } from "react";
import { SalesReturnDetailsScreen } from "@/features/returns/components/SalesReturnDetailsScreen";

export const metadata: Metadata = { title: "Sales return" };

// PAGES.md route /sales/returns/[id]; served as /sales/returns/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SalesReturnDetailsScreen />
    </Suspense>
  );
}
