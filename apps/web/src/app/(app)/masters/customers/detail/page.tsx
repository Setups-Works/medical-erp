import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerDetailsScreen } from "@/features/party/components/CustomerDetailsScreen";

export const metadata: Metadata = { title: "Customer" };

// PAGES.md route /masters/customers/[id]; served as /masters/customers/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <CustomerDetailsScreen />
    </Suspense>
  );
}
