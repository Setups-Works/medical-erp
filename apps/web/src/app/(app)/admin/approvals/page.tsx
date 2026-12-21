import type { Metadata } from "next";
import { Suspense } from "react";
import { ApprovalsScreen } from "@/features/approvals/components/ApprovalsScreen";

export const metadata: Metadata = { title: "Approvals" };

// PAGES.md routes /admin/approvals and /admin/approvals?type=purchase; the type is a query parameter, so it suits the static export.
export default function Page() {
  return (
    <Suspense>
      <ApprovalsScreen />
    </Suspense>
  );
}
