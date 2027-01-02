import type { Metadata } from "next";
import { NewPurchaseOrderPosScreen } from "@/features/purchase/components/NewPurchaseOrderPosScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New purchase order" };

// PAGES.md route /purchase/orders/new: a sub-page of Purchase orders, reached from its "New purchase order" button.
export default function Page() {
  return <TabPage><NewPurchaseOrderPosScreen /></TabPage>;
}
