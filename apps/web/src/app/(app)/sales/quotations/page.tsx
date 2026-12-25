import type { Metadata } from "next";
import { Suspense } from "react";
import { QuotationsScreen } from "@/features/quotations/components/QuotationsScreen";

export const metadata: Metadata = { title: "Quotations" };

export default function Page() {
  return (
    <Suspense>
      <QuotationsScreen />
    </Suspense>
  );
}
