import type { Metadata } from "next";
import { NewClaimScreen } from "@/features/returns/components/NewClaimScreen";

export const metadata: Metadata = { title: "New supplier claim" };

// A sub-page of Supplier claims (/purchase/claims): the batch grid is too wide for a drawer, so it has its own route.
export default function Page() {
  return <NewClaimScreen />;
}
