import type { Metadata } from "next";
import { Suspense } from "react";
import { SubstitutesScreen } from "@/features/catalog/components/SubstitutesScreen";

export const metadata: Metadata = { title: "Substitute medicines" };

// PAGES.md route /masters/items/[id]/substitutes; served as /masters/items/substitutes?id= (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <SubstitutesScreen />
    </Suspense>
  );
}
