import type { Metadata } from "next";
import { PurchaseInboxScreen } from "@/features/purchase/components/PurchaseInboxScreen";

export const metadata: Metadata = { title: "Purchase inbox" };

export default function Page() {
  return <PurchaseInboxScreen />;
}
