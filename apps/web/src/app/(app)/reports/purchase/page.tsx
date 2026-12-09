import type { Metadata } from "next";
import { Suspense } from "react";
import { PurchaseHistoryScreen } from "@/features/reports/components/PurchaseHistoryScreen";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";

export const metadata: Metadata = { title: "Purchase history" };

export default function Page() {
  return (
    <>
      <NoteReportOpened code="PURCHASE_HISTORY" />
      <Suspense fallback={null}>
        <PurchaseHistoryScreen />
      </Suspense>
    </>
  );
}
