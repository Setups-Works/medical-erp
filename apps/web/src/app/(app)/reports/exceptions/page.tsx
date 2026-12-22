import type { Metadata } from "next";
import { ExceptionReportScreen } from "@/features/reports/components/ExceptionReportScreen";

export const metadata: Metadata = { title: "Exception report" };

export default function Page() {
  return <ExceptionReportScreen />;
}
