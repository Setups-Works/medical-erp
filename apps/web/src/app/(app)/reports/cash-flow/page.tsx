import type { Metadata } from "next";
import { ReportTableScreen } from "@/features/analyticsReports/ReportTableScreen";

export const metadata: Metadata = { title: "Cash flow report" };

export default function Page() {
  return <ReportTableScreen kind="cash-flow" />;
}
