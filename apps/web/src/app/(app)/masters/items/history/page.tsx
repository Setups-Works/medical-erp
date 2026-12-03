import type { Metadata } from "next";
import { Suspense } from "react";
import { MedicineHistoryScreen } from "@/features/catalog/components/MedicineHistoryScreen";

export const metadata: Metadata = { title: "Medicine history" };

// PAGES.md route /masters/items/[id]/history; served as /masters/items/history?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <MedicineHistoryScreen />
    </Suspense>
  );
}
