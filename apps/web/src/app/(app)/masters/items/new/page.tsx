import type { Metadata } from "next";
import { Suspense } from "react";
import { AddMedicineScreen } from "@/features/catalog/components/AddMedicineScreen";

export const metadata: Metadata = { title: "Add medicine" };

export default function Page() {
  return (
    <Suspense>
      <AddMedicineScreen />
    </Suspense>
  );
}
