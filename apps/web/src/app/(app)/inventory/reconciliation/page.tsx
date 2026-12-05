import type { Metadata } from "next";
import { ReconciliationScreen } from "@/features/inventory/components/ReconciliationScreen";

export const metadata: Metadata = { title: "Stock reconciliation" };

export default function Page() {
  return <ReconciliationScreen />;
}
