import type { Metadata } from "next";
import { ReportTableScreen } from "@/features/analyticsReports/ReportTableScreen";

export const metadata: Metadata = { title: "Customer retention" };

export default function Page() {
  return <ReportTableScreen kind="retention" />;
}
