import type { Metadata } from "next";
import { PurchasePriceAnalysisScreen } from "@/features/purchase/components/PurchasePriceAnalysisScreen";

export const metadata: Metadata = { title: "Purchase price analysis" };

export default function Page() {
  return <PurchasePriceAnalysisScreen />;
}
