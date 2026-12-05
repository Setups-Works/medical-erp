import type { Metadata } from "next";
import { PurchaseOrdersScreen } from "@/features/purchase/components/PurchaseOrdersScreen";

export const metadata: Metadata = { title: "Purchase orders" };

export default function Page() {
  return <PurchaseOrdersScreen />;
}
