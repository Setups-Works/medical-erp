import type { Metadata } from "next";
import { WarehousesScreen } from "@/features/warehouses/components/WarehousesScreen";

export const metadata: Metadata = { title: "Warehouse management" };

export default function Page() {
  return <WarehousesScreen />;
}
