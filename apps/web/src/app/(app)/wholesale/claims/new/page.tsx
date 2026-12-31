import type { Metadata } from "next";
import { Suspense } from "react";
import { NewCustomerClaimScreen } from "@/features/returns/components/NewCustomerClaimScreen";

export const metadata: Metadata = { title: "New customer claim" };

// A sub-page of Customer claims (/wholesale/claims): the lines grid is too wide for a drawer, so it has its own route.
export default function Page() {
  return (
    <Suspense>
      <NewCustomerClaimScreen />
    </Suspense>
  );
}
