import type { Metadata } from "next";
import { Suspense } from "react";
import { EditMedicineScreen } from "@/features/catalog/components/EditMedicineScreen";

export const metadata: Metadata = { title: "Edit medicine" };

// PAGES.md route /masters/items/[id]/edit; served as /masters/items/edit?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <EditMedicineScreen />
    </Suspense>
  );
}
