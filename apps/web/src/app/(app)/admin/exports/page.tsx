import type { Metadata } from "next";
import { ExportCentreScreen } from "@/features/exportCentre/components/ExportCentreScreen";

export const metadata: Metadata = { title: "Export centre" };

// PAGES.md /admin/exports (RPT-11, ADM-07, SEC-11): exports as jobs, schedules by email, data classes.
export default function Page() {
  return <ExportCentreScreen />;
}
