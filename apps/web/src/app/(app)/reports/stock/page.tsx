import type { Metadata } from "next";
import { StockReportScreen } from "@/features/inventory/components/StockReportScreen";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";

export const metadata: Metadata = { title: "Stock report" };

export default function Page() {
  return (
    <>
      <NoteReportOpened code="STOCK" />
      <StockReportScreen />
    </>
  );
}
