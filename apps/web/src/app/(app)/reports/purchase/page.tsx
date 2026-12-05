import type { Metadata } from "next";
import { PurchaseHistoryScreen } from "@/features/reports/components/PurchaseHistoryScreen";

export const metadata: Metadata = { title: "Purchase history" };

export default function Page() {
  return <PurchaseHistoryScreen />;
}
