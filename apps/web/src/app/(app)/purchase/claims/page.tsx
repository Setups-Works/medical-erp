import type { Metadata } from "next";
import { Suspense } from "react";
import { ClaimsTrackingScreen } from "@/features/returns/components/ClaimsTrackingScreen";

export const metadata: Metadata = { title: "Return claims tracking" };

// The view (suppliers or retailers) is in the query, read on the client (static export), so the screen sits in Suspense.
export default function Page() {
  return (
    <Suspense>
      <ClaimsTrackingScreen />
    </Suspense>
  );
}
