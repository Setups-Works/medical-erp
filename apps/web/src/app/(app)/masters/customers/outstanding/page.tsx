import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerOutstandingScreen } from "@/features/party/components/CustomerOutstandingScreen";

export const metadata: Metadata = { title: "Customer outstanding" };

// PAGES.md route /masters/customers/[id]/outstanding; served as /masters/customers/outstanding?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <CustomerOutstandingScreen />
    </Suspense>
  );
}
