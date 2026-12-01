import type { Metadata } from "next";
import { Suspense } from "react";
import { MedicineDetailsScreen } from "@/features/catalog/components/MedicineDetailsScreen";

export const metadata: Metadata = { title: "Medicine details" };

// PAGES.md route /masters/items/[id]; served as /masters/items/detail?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <MedicineDetailsScreen />
    </Suspense>
  );
}
