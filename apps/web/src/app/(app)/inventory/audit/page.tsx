import type { Metadata } from "next";
import { StockCountsScreen } from "@/features/counts/components/StockCountsScreen";

export const metadata: Metadata = { title: "Stock audit" };

export default function Page() {
  return <StockCountsScreen />;
}
