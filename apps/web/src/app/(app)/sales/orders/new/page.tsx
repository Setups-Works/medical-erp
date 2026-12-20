import type { Metadata } from "next";
import { NewSalesOrderScreen } from "@/features/sales-orders/components/NewSalesOrderScreen";

export const metadata: Metadata = { title: "New sales order" };

// A sub-page of Sales orders, reached from its "New sales order" button.
export default function Page() {
  return <NewSalesOrderScreen />;
}
