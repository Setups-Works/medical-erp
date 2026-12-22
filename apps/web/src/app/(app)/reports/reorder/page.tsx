import type { Metadata } from "next";
import { ReorderReportScreen } from "@/features/reports/components/ReorderReportScreen";

export const metadata: Metadata = { title: "Reorder report" };

export default function Page() {
  return <ReorderReportScreen />;
}
