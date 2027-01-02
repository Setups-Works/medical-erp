import type { Metadata } from "next";
import { Suspense } from "react";
import { InvoiceFormRoute } from "@/features/sales/components/InvoiceFormRoute";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New wholesale invoice" };

// WHS-03: a distributor's invoice to a retailer. ?draft= opens a saved draft.
export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <InvoiceFormRoute wholesale />
      </Suspense>
    </TabPage>
  );
}
