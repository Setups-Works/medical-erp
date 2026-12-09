import type { Metadata } from "next";
import { ExpiryReportScreen } from "@/features/inventory/components/ExpiryReportScreen";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";

export const metadata: Metadata = { title: "Expiry report" };

export default function Page() {
  return (
    <>
      <NoteReportOpened code="EXPIRY" />
      <ExpiryReportScreen />
    </>
  );
}
