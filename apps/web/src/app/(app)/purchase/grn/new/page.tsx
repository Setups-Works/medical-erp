import type { Metadata } from "next";
import { Suspense } from "react";
import { NewGoodsReceiptScreen } from "@/features/purchase/components/NewGoodsReceiptScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New goods received note" };

// A sub-page of Goods received (/purchase/grn): the line grid is too wide for a drawer, so it has its own route.
export default function Page() {
  // Suspense: the form reads ?orders= (static export).
  return (
    <TabPage>
      <Suspense>
        <NewGoodsReceiptScreen />
      </Suspense>
    </TabPage>
  );
}
