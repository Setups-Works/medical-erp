import type { Metadata } from "next";
import { Suspense } from "react";
import { DosageLabelsScreen } from "@/features/sales/components/DosageLabelsScreen";

export const metadata: Metadata = { title: "Dosage labels" };

export default function Page() {
  return (
    <Suspense>
      <DosageLabelsScreen />
    </Suspense>
  );
}
