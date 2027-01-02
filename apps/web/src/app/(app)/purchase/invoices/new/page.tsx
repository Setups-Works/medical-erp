import type { Metadata } from "next";
import { Suspense } from "react";
import { PurchaseEntryScreen } from "@/features/purchase/components/PurchaseEntryScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "Create purchase invoice" };

export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <PurchaseEntryScreen />
      </Suspense>
    </TabPage>
  );
}
