import type { Metadata } from "next";
import { NewSalesOrderScreen } from "@/features/sales-orders/components/NewSalesOrderScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "New sales order" };

// A sub-page of Sales orders, reached from its "New sales order" button.
export default function Page() {
  return <TabPage><NewSalesOrderScreen /></TabPage>;
}
