import type { Metadata } from "next";
import { LowStockScreen } from "@/features/inventory/components/LowStockScreen";

export const metadata: Metadata = { title: "Low stock" };

export default function Page() {
  return <LowStockScreen />;
}
