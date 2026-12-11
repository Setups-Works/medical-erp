import type { Metadata } from "next";
import { Suspense } from "react";
import { NewClaimScreen } from "@/features/returns/components/NewClaimScreen";

export const metadata: Metadata = { title: "New supplier claim" };

// A sub-page of Supplier claims (/purchase/claims): the batch grid is too wide for a drawer, so it has its own route.
// Damage management opens it with a batch in the query (read on the client: static export), so the screen sits in Suspense.
export default function Page() {
  return (
    <Suspense>
      <NewClaimScreen />
    </Suspense>
  );
}
