import type { Metadata } from "next";
import { Suspense } from "react";
import { ChequeBounceScreen } from "@/features/payment/components/ChequeBounceScreen";

export const metadata: Metadata = { title: "Cheque bounce" };

// The receipt is a query parameter (?id=), so the page suits the static export.
export default function Page() {
  return (
    <Suspense>
      <ChequeBounceScreen />
    </Suspense>
  );
}
