import type { Metadata } from "next";
import { AuditScreen } from "@/features/reports/components/AuditScreen";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";

export const metadata: Metadata = { title: "Audit report" };

export default function Page() {
  return (
    <>
      <NoteReportOpened code="AUDIT" />
      <AuditScreen />
    </>
  );
}
