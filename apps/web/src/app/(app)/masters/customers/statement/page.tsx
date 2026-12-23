import type { Metadata } from "next";
import { Suspense } from "react";
import { StatementScreen } from "@/features/party/components/StatementScreen";

export const metadata: Metadata = { title: "Customer statement" };

// PAGES.md route /masters/customers/[id]/statement; served as /masters/customers/statement?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <StatementScreen kind="customers" />
    </Suspense>
  );
}
