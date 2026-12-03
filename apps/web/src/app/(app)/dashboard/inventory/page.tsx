import type { Metadata } from "next";
import { InventoryDashboardScreen } from "@/features/inventory/components/InventoryDashboardScreen";

export const metadata: Metadata = { title: "Inventory dashboard" };

export default function Page() {
  return <InventoryDashboardScreen />;
}
