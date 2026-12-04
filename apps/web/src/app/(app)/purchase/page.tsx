import type { Metadata } from "next";
import { PurchaseDashboardScreen } from "@/features/purchase/components/PurchaseDashboardScreen";

export const metadata: Metadata = { title: "Purchase dashboard" };

export default function Page() {
  return <PurchaseDashboardScreen />;
}
