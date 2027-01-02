import type { Metadata } from "next";
import { Suspense } from "react";
import { InvoiceFormRoute } from "@/features/sales/components/InvoiceFormRoute";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New sales invoice" };

// ?draft= opens a saved draft.
export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <InvoiceFormRoute />
      </Suspense>
    </TabPage>
  );
}
