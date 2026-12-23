import type { Metadata } from "next";
import { ReportTableScreen } from "@/features/analyticsReports/ReportTableScreen";

export const metadata: Metadata = { title: "Tax report" };

export default function Page() {
  return <ReportTableScreen kind="gst" />;
}
