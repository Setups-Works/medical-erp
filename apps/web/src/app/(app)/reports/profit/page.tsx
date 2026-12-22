import type { Metadata } from "next";
import { ProfitReportScreen } from "@/features/reports/components/ProfitReportScreen";

export const metadata: Metadata = { title: "Profit report" };

export default function Page() {
  return <ProfitReportScreen />;
}
