import type { Metadata } from "next";
import { Suspense } from "react";
import { PortalScreen } from "@/features/portal/components/PortalScreen";

export const metadata: Metadata = { title: "Retailer portal", robots: { index: false } };

export default function Page() {
  return (
    <Suspense>
      <PortalScreen />
    </Suspense>
  );
}
