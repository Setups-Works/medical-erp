import type { Metadata } from "next";
import { Suspense } from "react";
import { PrescriptionBillingScreen } from "@/features/compliance/components/PrescriptionBillingScreen";
import { TabPage } from "@/features/workTabs/components/TabPage";

export const metadata: Metadata = { title: "POS billing" };

/**
 * /sales/pos is the existing counter route. It shows POS line columns; `?rx=<prescription id>` keeps the POS-06
 * prescription-link flow on the same route. `rx` is read on the client (static export).
 */
export default function Page() {
  return (
    <TabPage>
      <Suspense>
        <PrescriptionBillingScreen />
      </Suspense>
    </TabPage>
  );
}
