import type { Metadata } from "next";
import { Suspense } from "react";
import { BranchesScreen } from "@/features/branches/components/BranchesScreen";

export const metadata: Metadata = { title: "Branches" };

export default function Page() {
  // useSearchParams needs a Suspense boundary in a static export.
  return (
    <Suspense>
      <BranchesScreen />
    </Suspense>
  );
}
