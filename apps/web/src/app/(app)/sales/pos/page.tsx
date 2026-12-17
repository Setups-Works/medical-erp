import type { Metadata } from "next";
import { Suspense } from "react";
import { PrescriptionBillingScreen } from "@/features/compliance/components/PrescriptionBillingScreen";

export const metadata: Metadata = { title: "Prescription-linked billing" };

/**
 * /sales/pos?rx=<prescription id> (POS-06). Counter billing is the P6 page that will replace or extend this one: until
 * then this page only links an existing posted sale to a captured prescription. `rx` is read on the client (static export).
 */
export default function Page() {
  return (
    <Suspense>
      <PrescriptionBillingScreen />
    </Suspense>
  );
}
