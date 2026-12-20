import type { Metadata } from "next";
import { WarehouseSettingsScreen } from "@/features/warehouses/components/WarehouseSettingsScreen";

export const metadata: Metadata = { title: "Warehouse settings" };

export default function Page() {
  return <WarehouseSettingsScreen />;
}
