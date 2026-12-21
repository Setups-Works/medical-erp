import type { Metadata } from "next";
import { Suspense } from "react";
import { ApprovalsScreen } from "@/features/approvals/components/ApprovalsScreen";

export const metadata: Metadata = { title: "Discount approvals" };

// PAGES.md route /sales/approvals: the approvals screen fixed to the discount kind (POS-21, PLT-19).
export default function Page() {
  return (
    <Suspense>
      <ApprovalsScreen fixedType="discount" />
    </Suspense>
  );
}
