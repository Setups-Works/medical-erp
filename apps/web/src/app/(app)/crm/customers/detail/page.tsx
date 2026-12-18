import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerHistoryScreen } from "@/features/crm/components/CustomerHistoryScreen";

export const metadata: Metadata = { title: "Customer purchase history" };

// PAGES.md route /crm/customers/[id]; served as /crm/customers/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <CustomerHistoryScreen />
    </Suspense>
  );
}
