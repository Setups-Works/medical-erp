import type { Metadata } from "next";
import { StockMovementsScreen } from "@/features/inventory/components/StockMovementsScreen";

export const metadata: Metadata = { title: "Stock movement" };

export default function Page() {
  return <StockMovementsScreen />;
}
