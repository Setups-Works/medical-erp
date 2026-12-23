import type { Metadata } from "next";
import { Suspense } from "react";
import { RiderSharingScreen } from "@/features/delivery/components/RiderSharingScreen";

export const metadata: Metadata = { title: "Share your location", robots: { index: false, follow: false }, referrer: "no-referrer" };

// The page a rider shares their position from (DLV-02). No sign-in; the token in the address is the key.
export default function Page() {
  return (
    <Suspense>
      <RiderSharingScreen />
    </Suspense>
  );
}
