import type { Metadata } from "next";
import { SalesmanReportScreen } from "@/features/salesmanReport/components/SalesmanReportScreen";

export const metadata: Metadata = { title: "Salesman report" };

// PAGES.md /reports/salesmen (WHS-09): representative performance and commission.
export default function Page() {
  return <SalesmanReportScreen />;
}
