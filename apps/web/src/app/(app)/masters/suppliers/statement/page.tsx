import type { Metadata } from "next";
import { Suspense } from "react";
import { StatementScreen } from "@/features/party/components/StatementScreen";

export const metadata: Metadata = { title: "Supplier statement" };

// The supplier twin of /masters/customers/[id]/statement (PTY-13); served as /masters/suppliers/statement?id=.
export default function Page() {
  return (
    <Suspense>
      <StatementScreen kind="suppliers" />
    </Suspense>
  );
}
