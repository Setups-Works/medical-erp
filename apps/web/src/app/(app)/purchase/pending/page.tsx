import type { Metadata } from "next";
import { PendingPurchasesScreen } from "@/features/purchase/components/PendingPurchasesScreen";

export const metadata: Metadata = { title: "Pending purchases" };

export default function Page() {
  return <PendingPurchasesScreen />;
}
