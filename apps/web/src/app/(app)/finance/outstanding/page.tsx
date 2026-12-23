import type { Metadata } from "next";
import { Suspense } from "react";
import { OutstandingReportsScreen } from "@/features/party/components/OutstandingReportsScreen";

export const metadata: Metadata = { title: "Outstanding reports" };

// PAGES.md /finance/outstanding (ACC-09): receivable and payable ageing in one place. The tab is a query parameter.
export default function Page() {
  return (
    <Suspense>
      <OutstandingReportsScreen />
    </Suspense>
  );
}
