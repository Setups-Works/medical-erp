import type { Metadata } from "next";
import { SalesPerformanceScreen } from "@/features/salesPerformance/components/SalesPerformanceScreen";

export const metadata: Metadata = { title: "Sales performance" };

// PAGES.md /reports/sales-performance (ANX-03, WHS-09): customer, salesman, medicine and supplier performance.
export default function Page() {
  return <SalesPerformanceScreen />;
}
