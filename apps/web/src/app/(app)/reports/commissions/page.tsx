import type { Metadata } from "next";
import { ReportTableScreen } from "@/features/analyticsReports/ReportTableScreen";

export const metadata: Metadata = { title: "Commission & TDS register" };

export default function Page() {
  return <ReportTableScreen kind="commissions" />;
}
