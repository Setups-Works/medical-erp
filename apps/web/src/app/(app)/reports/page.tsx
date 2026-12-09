import type { Metadata } from "next";
import { ReportsCentreScreen } from "@/features/reportsCentre/components/ReportsCentreScreen";

export const metadata: Metadata = { title: "Reports centre" };

export default function Page() {
  return <ReportsCentreScreen />;
}
