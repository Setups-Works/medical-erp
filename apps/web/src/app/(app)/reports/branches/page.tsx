import type { Metadata } from "next";
import { Suspense } from "react";
import { BranchComparisonScreen } from "@/features/reports/components/BranchComparisonScreen";

export const metadata: Metadata = { title: "Branch comparison" };

export default function Page() {
  return (
    <Suspense>
      <BranchComparisonScreen />
    </Suspense>
  );
}
