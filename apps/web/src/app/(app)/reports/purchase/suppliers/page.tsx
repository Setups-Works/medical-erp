import type { Metadata } from "next";
import { Suspense } from "react";
import { SupplierWisePurchaseScreen } from "@/features/reports/components/SupplierWisePurchaseScreen";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";

export const metadata: Metadata = { title: "Supplier-wise purchase" };

export default function Page() {
  return (
    <>
      <NoteReportOpened code="PURCHASE_SUPPLIERS" />
      <Suspense fallback={null}>
        <SupplierWisePurchaseScreen />
      </Suspense>
    </>
  );
}
