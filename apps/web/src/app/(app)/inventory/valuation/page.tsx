import type { Metadata } from "next";
import { ValuationScreen } from "@/features/inventory/components/ValuationScreen";

export const metadata: Metadata = { title: "Stock valuation" };

export default function Page() {
  return <ValuationScreen />;
}
