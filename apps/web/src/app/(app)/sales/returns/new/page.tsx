import type { Metadata } from "next";
import { Suspense } from "react";
import { NewSalesReturnScreen } from "@/features/returns/components/NewSalesReturnScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "Create sales return" };

export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <NewSalesReturnScreen />
      </Suspense>
    </TabPage>
  );
}
