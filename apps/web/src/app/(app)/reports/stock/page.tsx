import type { Metadata } from "next";
import { StockReportScreen } from "@/features/inventory/components/StockReportScreen";

export const metadata: Metadata = { title: "Stock report" };

export default function Page() {
  return <StockReportScreen />;
}
