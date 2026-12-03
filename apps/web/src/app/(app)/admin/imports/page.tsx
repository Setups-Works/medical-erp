import type { Metadata } from "next";
import { Suspense } from "react";
import { ImportCentreScreen } from "@/features/imports/components/ImportCentreScreen";

export const metadata: Metadata = { title: "Import centre" };

// PAGES.md routes /admin/imports and /admin/imports?type=items: the type and the open job come from the query string (static export, ADR-0003).
export default function Page() {
  return (
    <Suspense>
      <ImportCentreScreen />
    </Suspense>
  );
}
