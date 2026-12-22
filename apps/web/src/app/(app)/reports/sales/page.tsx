import type { Metadata } from "next";
import { SalesReportScreen } from "@/features/reports/components/SalesReportScreen";

export const metadata: Metadata = { title: "Sales report" };

export default function Page() {
  return <SalesReportScreen />;
}
